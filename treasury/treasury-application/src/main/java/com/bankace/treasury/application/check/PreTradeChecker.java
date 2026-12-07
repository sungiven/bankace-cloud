package com.bankace.treasury.application.check;

import com.bankace.common.error.BusinessException;
import com.bankace.common.money.Money;
import com.bankace.treasury.application.contracts.ContractService;
import com.bankace.treasury.application.limits.LimitService;
import com.bankace.treasury.application.port.TreasuryParameters;
import com.bankace.treasury.application.refdata.BusinessCalendarService;
import com.bankace.treasury.application.refdata.CounterpartyBalanceService;
import com.bankace.treasury.application.refdata.ReferenceDataService;
import com.bankace.treasury.domain.check.CheckCode;
import com.bankace.treasury.domain.check.CheckLevel;
import com.bankace.treasury.domain.check.CheckResult;
import com.bankace.treasury.domain.check.TreasuryErrorCode;
import com.bankace.treasury.domain.contracts.ContractRule;
import com.bankace.treasury.domain.contracts.PurposeContract;
import com.bankace.treasury.domain.limits.LimitKey;
import com.bankace.treasury.domain.limits.LimitLine;
import com.bankace.treasury.domain.pricing.PricingResult;
import com.bankace.treasury.domain.pricing.Side;
import com.bankace.treasury.domain.quote.QuoteTerms;
import com.bankace.treasury.domain.refdata.BusinessCalendar;
import com.bankace.treasury.domain.refdata.Counterparty;
import com.bankace.treasury.domain.refdata.CurrencyPair;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 成交前检查（spec §5.6.3，不含报价时效/一致性两项）。检查项按固定顺序返回：
 * 名义 → 起息日（过去/非营业日/非即期） → 余额 → 限额(集团/对手/产品) → 合同 → 偏离。
 * 若传入 contractNo 但合同不存在 → TRE-4001；合同未触发时（非居民/卖出/USD 基础/不超阈值）传入的合同号被忽略。
 */
@Service
public class PreTradeChecker {
    private static final BigDecimal DEV_WARN = new BigDecimal("0.5");
    private static final BigDecimal DEV_BLOCK = new BigDecimal("5");
    private static final int SPOT_DAYS = 2;

    private final ReferenceDataService refdata;
    private final CounterpartyBalanceService balances;
    private final LimitService limits;
    private final ContractService contracts;
    private final BusinessCalendarService calendars;
    private final TreasuryParameters params;

    public PreTradeChecker(ReferenceDataService refdata, CounterpartyBalanceService balances, LimitService limits,
            ContractService contracts, BusinessCalendarService calendars, TreasuryParameters params) {
        this.refdata = refdata;
        this.balances = balances;
        this.limits = limits;
        this.contracts = contracts;
        this.calendars = calendars;
        this.params = params;
    }

    @Transactional(readOnly = true)
    public List<CheckResult> check(QuoteTerms req, PricingResult p) {
        CurrencyPair pair = refdata.currencyPair(req.pair());
        Counterparty cp = refdata.counterparty(req.counterpartyCode());
        PurposeContract contract = null;
        if (req.contractNo() != null && !req.contractNo().isBlank()) {
            contract = contracts.find(req.contractNo()).orElseThrow(() ->
                    new BusinessException(TreasuryErrorCode.UNKNOWN_REFERENCE, "未知合同: " + req.contractNo()));
        }
        String base = pair.baseCcy();
        String term = pair.termCcy();
        LocalDate businessDate = params.businessDate();
        List<CheckResult> out = new ArrayList<>();

        // 名义
        BigDecimal n = req.notional();
        if (n.signum() <= 0) {
            block(out, CheckCode.NOTIONAL_NOT_POSITIVE, "名义金额必须大于 0", Map.of("notional", n));
        } else if (n.stripTrailingZeros().scale() > Money.decimals(base)) {
            block(out, CheckCode.NOTIONAL_PRECISION, "名义金额小数位超过 " + base + " 允许的 " + Money.decimals(base) + " 位",
                    Map.of("notional", n, "currency", base));
        }

        // 起息日
        BusinessCalendar calendar = calendars.calendarFor(base, term);
        if (req.valueDate().isBefore(businessDate)) {
            block(out, CheckCode.VALUE_DATE_IN_PAST, "起息日早于业务日",
                    Map.of("valueDate", req.valueDate(), "businessDate", businessDate));
        }
        if (!calendar.isBusinessDay(req.valueDate(), base, term)) {
            block(out, CheckCode.VALUE_DATE_NON_BUSINESS, "起息日不是营业日",
                    Map.of("valueDate", req.valueDate(), "currencies", List.of(base, term)));
        }
        // 即期：起息日必须为 业务日 + 2 个共同营业日（base、term 及 '*' 日历）
        LocalDate spot = calendar.addBusinessDays(businessDate, SPOT_DAYS, base, term);
        if (!req.valueDate().equals(spot)) {
            block(out, CheckCode.VALUE_DATE_NOT_SPOT, "起息日不是即期起息日（T+2 营业日）",
                    Map.of("expected", spot, "actual", req.valueDate()));
        }

        // 对手余额：BUY 付 term（对价），SELL 付 base（名义）
        String payCcy = req.side() == Side.BUY ? term : base;
        BigDecimal need = req.side() == Side.BUY ? p.counterAmount() : n;
        BigDecimal have = balances.balanceOf(cp.code(), payCcy);
        if (have.compareTo(need) < 0) {
            block(out, CheckCode.INSUFFICIENT_BALANCE, "对手 " + payCcy + " 结算余额不足",
                    Map.of("currency", payCcy, "required", need, "balance", have));
        }

        // 限额（即期：集团/对手/产品）；未配置限额行视为不可交易（fail-closed）
        BigDecimal usd = p.usdEquivalent();
        for (LimitKey k : LimitKey.spotKeys(cp.code())) {
            limits.find(k).ifPresentOrElse(l -> l.preTradeCheck(usd).ifPresent(out::add),
                    () -> out.add(LimitLine.notConfigured(k)));
        }

        // 合同
        new ContractRule(params.baseCurrency(), params.contractThresholdUsd())
                .check(cp.resident(), cp.code(), req.side(), base, usd, contract).ifPresent(out::add);

        // 偏离（deviationPct 为百分数）
        BigDecimal dev = p.deviationPct();
        if (dev.compareTo(DEV_BLOCK) > 0) {
            block(out, CheckCode.DEVIATION_BLOCKED, "客户价偏离中间价超过 5%", Map.of("deviationPct", dev));
        } else if (dev.compareTo(DEV_WARN) > 0) {
            out.add(new CheckResult(CheckCode.DEVIATION_AUTH_REQUIRED, CheckLevel.WARN,
                    "客户价偏离中间价超过 0.5%，须填写偏离授权理由", Map.of("deviationPct", dev)));
        }
        return out;
    }

    /**
     * 批准时复检：以成交落库字段重建的要素与定价，重跑同一组硬检查，仅返回 BLOCK 项（WARN 在批准时无意义；
     * 报价时效/一致性不属于本方法）。限额读取不加锁：批准时调用方须先按全局顺序取齐行锁再调用。
     */
    @Transactional(readOnly = true)
    public List<CheckResult> checkForApproval(QuoteTerms req, PricingResult p) {
        return check(req, p).stream().filter(c -> c.level() == CheckLevel.BLOCK).toList();
    }

    private static void block(List<CheckResult> out, CheckCode code, String msg, Map<String, Object> details) {
        out.add(new CheckResult(code, CheckLevel.BLOCK, msg, details));
    }
}
