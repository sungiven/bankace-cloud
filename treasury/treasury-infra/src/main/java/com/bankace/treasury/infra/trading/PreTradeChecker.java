package com.bankace.treasury.infra.trading;

import com.bankace.common.error.BusinessException;
import com.bankace.common.money.Money;
import com.bankace.treasury.infra.TreasuryProperties;
import com.bankace.treasury.infra.contracts.ContractRepository;
import com.bankace.treasury.infra.contracts.PurposeContractEntity;
import com.bankace.treasury.infra.limits.LimitLevel;
import com.bankace.treasury.infra.limits.LimitLineEntity;
import com.bankace.treasury.infra.limits.LimitRepository;
import com.bankace.treasury.infra.pricing.PricingResult;
import com.bankace.treasury.infra.pricing.Side;
import com.bankace.treasury.infra.refdata.BusinessCalendar;
import com.bankace.treasury.infra.refdata.Counterparty;
import com.bankace.treasury.infra.refdata.CounterpartyBalance;
import com.bankace.treasury.infra.refdata.CounterpartyBalanceRepository;
import com.bankace.treasury.infra.refdata.CounterpartyRepository;
import com.bankace.treasury.infra.refdata.CurrencyPair;
import com.bankace.treasury.infra.refdata.CurrencyPairRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 成交前检查（spec §5.6.3，不含报价时效/一致性两项）。检查项按固定顺序返回：
 * 名义 → 起息日（过去/非营业日/非即期） → 余额 → 限额(集团/对手/产品) → 合同 → 偏离。
 * 若传入 contractNo 但合同不存在 → TRE-4001；合同未触发时（非居民/卖出/USD 基础/不超阈值）传入的合同号被忽略。
 */
@Component
public class PreTradeChecker {
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal WARN_RATIO = new BigDecimal("0.8");
    private static final BigDecimal DEV_WARN = new BigDecimal("0.5");
    private static final BigDecimal DEV_BLOCK = new BigDecimal("5");
    private static final int SPOT_DAYS = 2;

    private final CurrencyPairRepository pairs;
    private final CounterpartyRepository counterparties;
    private final CounterpartyBalanceRepository balances;
    private final LimitRepository limits;
    private final ContractRepository contracts;
    private final BusinessCalendar calendar;
    private final TreasuryProperties props;

    public PreTradeChecker(CurrencyPairRepository pairs, CounterpartyRepository counterparties,
            CounterpartyBalanceRepository balances, LimitRepository limits, ContractRepository contracts,
            BusinessCalendar calendar, TreasuryProperties props) {
        this.pairs = pairs;
        this.counterparties = counterparties;
        this.balances = balances;
        this.limits = limits;
        this.contracts = contracts;
        this.calendar = calendar;
        this.props = props;
    }

    @Transactional(readOnly = true)
    public List<CheckResult> check(QuoteRequest req, PricingResult p) {
        CurrencyPair pair = pairs.findById(req.pair()).orElseThrow(() ->
                new BusinessException(TreasuryErrorCode.UNKNOWN_REFERENCE, "未知币种对: " + req.pair()));
        Counterparty cp = counterparties.findById(req.counterpartyCode()).orElseThrow(() ->
                new BusinessException(TreasuryErrorCode.UNKNOWN_REFERENCE, "未知对手: " + req.counterpartyCode()));
        PurposeContractEntity contract = null;
        if (req.contractNo() != null && !req.contractNo().isBlank()) {
            contract = contracts.findById(req.contractNo()).orElseThrow(() ->
                    new BusinessException(TreasuryErrorCode.UNKNOWN_REFERENCE, "未知合同: " + req.contractNo()));
        }
        String base = pair.getBaseCcy();
        String term = pair.getTermCcy();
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
        if (req.valueDate().isBefore(props.getBusinessDate())) {
            block(out, CheckCode.VALUE_DATE_IN_PAST, "起息日早于业务日",
                    Map.of("valueDate", req.valueDate(), "businessDate", props.getBusinessDate()));
        }
        if (!calendar.isBusinessDay(req.valueDate(), base, term)) {
            block(out, CheckCode.VALUE_DATE_NON_BUSINESS, "起息日不是营业日",
                    Map.of("valueDate", req.valueDate(), "currencies", List.of(base, term)));
        }
        // 即期：起息日必须为 业务日 + 2 个共同营业日（base、term 及 '*' 日历）
        LocalDate spot = calendar.addBusinessDays(props.getBusinessDate(), SPOT_DAYS, base, term);
        if (!req.valueDate().equals(spot)) {
            block(out, CheckCode.VALUE_DATE_NOT_SPOT, "起息日不是即期起息日（T+2 营业日）",
                    Map.of("expected", spot, "actual", req.valueDate()));
        }

        // 对手余额：BUY 付 term（对价），SELL 付 base（名义）
        String payCcy = req.side() == Side.BUY ? term : base;
        BigDecimal need = req.side() == Side.BUY ? p.counterAmount() : n;
        BigDecimal have = balances.findById(new CounterpartyBalance.Key(cp.getCode(), payCcy))
                .map(CounterpartyBalance::getBalance).orElse(BigDecimal.ZERO);
        if (have.compareTo(need) < 0) {
            block(out, CheckCode.INSUFFICIENT_BALANCE, "对手 " + payCcy + " 结算余额不足",
                    Map.of("currency", payCcy, "required", need, "balance", have));
        }

        // 限额（即期：集团/对手/产品）
        BigDecimal usd = p.usdEquivalent();
        limitCheck(out, LimitLevel.GROUP, "FX_ALL", usd);
        limitCheck(out, LimitLevel.COUNTERPARTY, cp.getCode(), usd);
        limitCheck(out, LimitLevel.PRODUCT, "SPOT", usd);

        // 合同
        boolean required = cp.isResident() && req.side() == Side.BUY && !base.equals(props.getBaseCurrency())
                && usd.compareTo(props.getContractThresholdUsd()) > 0;
        if (required) {
            String reason = null;
            if (contract == null) reason = "居民对手购汇超过阈值，须引用已登记/已核验合同";
            else if (!contract.getCounterpartyCode().equals(cp.getCode())) reason = "合同不属于该对手";
            else if (!List.of("REGISTERED", "VERIFIED").contains(contract.getStatus())) reason = "合同状态不可用: " + contract.getStatus();
            else if (contract.available().compareTo(usd) < 0) reason = "合同可用额度不足";
            if (reason != null) {
                Map<String, Object> d = new LinkedHashMap<>();
                d.put("usdEquivalent", usd);
                d.put("thresholdUsd", props.getContractThresholdUsd());
                if (contract != null) {
                    d.put("contractNo", contract.getContractNo());
                    d.put("available", contract.available());
                }
                block(out, CheckCode.CONTRACT_REQUIRED, reason, d);
            } else {
                out.add(new CheckResult(CheckCode.CONTRACT_BACKFILL, CheckLevel.WARN,
                        "引用合同 " + contract.getContractNo() + "，批准时将回填合同台账",
                        Map.of("contractNo", contract.getContractNo(), "usdEquivalent", usd,
                                "available", contract.available())));
            }
        }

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
     * 批准时复检：以成交落库字段重建请求与定价，重跑同一组硬检查，仅返回 BLOCK 项（WARN 在批准时无意义；
     * 报价时效/一致性不属于本方法）。注意：此处读取限额不加锁，批准时的并发限额占用由 Task 13 加锁再校验。
     */
    @Transactional(readOnly = true)
    public List<CheckResult> checkForApproval(DealEntity d) {
        QuoteRequest req = new QuoteRequest(d.getPair(), d.getSide(), d.getNotional(), d.getSpreadMethod(),
                d.getSpreadValue(), d.getCounterpartyCode(), d.getValueDate(), d.getContractNo());
        PricingResult p = new PricingResult(d.getMid(), d.getBid(), d.getOffer(), d.getEffectiveSpread(),
                d.getClientRate(), d.getCounterAmount(), d.getSpreadIncome(), d.getDeviationPct(),
                d.getUsdEquivalent());
        return check(req, p).stream().filter(c -> c.level() == CheckLevel.BLOCK).toList();
    }

    private void limitCheck(List<CheckResult> out, LimitLevel level, String refKey, BigDecimal usd) {
        LimitLineEntity l = limits.findByLevelAndRefKey(level, refKey).orElse(null);
        if (l == null) {
            // 未配置限额行视为不可交易（fail-closed）
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("level", level.name());
            d.put("refKey", refKey);
            d.put("configured", false);
            out.add(new CheckResult(CheckCode.LIMIT_EXCEEDED, CheckLevel.BLOCK,
                    level + "/" + refKey + " 未配置限额", d));
            return;
        }
        BigDecimal after = l.getUsedAmount().add(usd);
        BigDecimal ratio = after.multiply(HUNDRED).divide(l.getLimitAmount(), 2, RoundingMode.HALF_UP);
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("level", level.name());
        d.put("refKey", refKey);
        d.put("used", l.getUsedAmount());
        d.put("after", after);
        d.put("limit", l.getLimitAmount());
        d.put("ratio", ratio);
        if (after.compareTo(l.getLimitAmount()) >= 0) {
            out.add(new CheckResult(CheckCode.LIMIT_EXCEEDED, CheckLevel.BLOCK,
                    l.getName() + " 限额占用将达到 100%", d));
        } else if (after.compareTo(l.getLimitAmount().multiply(WARN_RATIO)) >= 0) {
            out.add(new CheckResult(CheckCode.LIMIT_WARNING, CheckLevel.WARN,
                    l.getName() + " 限额占用将达到 80% 以上", d));
        }
    }

    private static void block(List<CheckResult> out, CheckCode code, String msg, Map<String, Object> details) {
        out.add(new CheckResult(code, CheckLevel.BLOCK, msg, details));
    }
}
