package com.bankace.treasury.infra.trading;

import com.bankace.common.error.BusinessException;
import com.bankace.common.error.CommonErrorCode;
import com.bankace.common.security.CurrentUser;
import com.bankace.treasury.application.check.PreTradeChecker;
import com.bankace.treasury.application.port.QuoteStore;
import com.bankace.treasury.application.refdata.ReferenceDataService;
import com.bankace.treasury.domain.check.CheckCode;
import com.bankace.treasury.domain.check.CheckLevel;
import com.bankace.treasury.domain.check.CheckResult;
import com.bankace.treasury.domain.check.TreasuryErrorCode;
import com.bankace.treasury.domain.quote.Quote;
import com.bankace.treasury.domain.quote.QuoteTerms;
import com.bankace.treasury.infra.TreasuryProperties;
import com.bankace.treasury.domain.pricing.PricingResult;
import com.bankace.treasury.domain.refdata.CurrencyPair;
import com.bankace.treasury.infra.trading.event.DealEventPublisher;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DealService {
    private final QuoteStore quoteStore;
    private final PreTradeChecker checker;
    private final DealRepository deals;
    private final DealAuditRepository audits;
    private final DealNumberGenerator numbers;
    private final DealEventPublisher events;
    private final ReferenceDataService refdata;
    private final TreasuryProperties props;

    public DealService(QuoteStore quoteStore, PreTradeChecker checker, DealRepository deals,
            DealAuditRepository audits, DealNumberGenerator numbers, DealEventPublisher events,
            ReferenceDataService refdata, TreasuryProperties props) {
        this.quoteStore = quoteStore;
        this.checker = checker;
        this.deals = deals;
        this.audits = audits;
        this.numbers = numbers;
        this.events = events;
        this.refdata = refdata;
        this.props = props;
    }

    @Transactional
    public DealEntity submit(SubmitDealRequest in, CurrentUser user) {
        // 先非破坏性读取：可补救的错误（4222/4223）不消费报价；"单次有效"指一张报价只能成交一次，而非只能尝试一次。
        Quote q = quoteStore.peek(in.quoteId()).orElseThrow(() -> blocked(
                CheckCode.QUOTE_EXPIRED, "报价已过期或已被使用", Map.of("quoteId", in.quoteId())));
        QuoteTerms sr = q.request();
        PricingResult p = q.pricing();
        if (!sameElements(in.request().toTerms(), sr) || in.clientRate().compareTo(p.clientRate()) != 0) {
            quoteStore.take(in.quoteId()); // 要素不符：作废报价，防止用同一报价反复试探价格
            throw blocked(CheckCode.QUOTE_MISMATCH, "提交要素与报价不一致", Map.of("quoteId", in.quoteId()));
        }
        // 不信任报价中存储的检查结果（JSON 往返后 details 类型丢失）：以报价锁定的请求与价格重跑
        List<CheckResult> checks = checker.check(sr, p);
        if (checks.stream().anyMatch(c -> c.level() == CheckLevel.BLOCK)) {
            quoteStore.take(in.quoteId()); // 锁价报价上的 BLOCK 重试不会改变（除时间因素），一并作废
            throw new BusinessException(TreasuryErrorCode.PRE_TRADE_BLOCKED, "成交前检查未通过", checks);
        }
        boolean needReason = checks.stream().anyMatch(c -> c.code() == CheckCode.DEVIATION_AUTH_REQUIRED);
        if (needReason && (in.deviationReason() == null || in.deviationReason().isBlank())) {
            throw new BusinessException(TreasuryErrorCode.DEVIATION_REASON_REQUIRED, "偏离超 0.5%，须填写偏离授权理由", checks);
        }
        if (!in.acknowledgeWarnings() && checks.stream().anyMatch(c -> c.level() == CheckLevel.WARN)) {
            throw new BusinessException(TreasuryErrorCode.WARNINGS_NOT_ACKNOWLEDGED, "存在未确认的警告", checks);
        }

        // 落库前才真正消费（GETDEL）；取不到说明并发请求已抢先消费。
        // 注意 Redis GETDEL 在 DB 事务之外：此后若 DB 失败，报价已被消费（安全方向，需重新取价）。
        quoteStore.take(in.quoteId()).orElseThrow(() -> blocked(
                CheckCode.QUOTE_EXPIRED, "报价已过期或已被使用", Map.of("quoteId", in.quoteId())));

        CurrencyPair cp = refdata.currencyPair(sr.pair());
        DealEntity d = new DealEntity(numbers.next());
        d.setProduct("SPOT");
        d.setSide(sr.side());
        d.setPair(sr.pair());
        d.setBaseCcy(cp.baseCcy());
        d.setTermCcy(cp.termCcy());
        d.setNotional(sr.notional());
        d.setMid(p.mid());
        d.setBid(p.bid());
        d.setOffer(p.offer());
        d.setSpreadMethod(sr.spreadMethod());
        d.setSpreadValue(sr.spreadValue());
        d.setEffectiveSpread(p.effectiveSpread());
        d.setClientRate(p.clientRate());
        d.setCounterAmount(p.counterAmount());
        d.setSpreadIncome(p.spreadIncome());
        d.setDeviationPct(p.deviationPct());
        d.setUsdEquivalent(p.usdEquivalent());
        d.setCounterpartyCode(sr.counterpartyCode());
        d.setTradeDate(props.getBusinessDate());
        d.setValueDate(sr.valueDate());
        d.setBook(in.book());
        d.setContractNo(sr.contractNo());
        d.setDeviationReason(in.deviationReason() == null || in.deviationReason().isBlank() ? null : in.deviationReason().trim());
        d.setStatus(DealStatus.PENDING_REVIEW);
        d.setMakerId(user.userId());
        d.setMakerName(user.name());
        deals.save(d);
        audits.save(new DealAuditEntity(d.getDealNo(), user.userId(), user.name(), roleOf(user), "SUBMIT", d.getDeviationReason()));
        events.submitted(d);
        return d;
    }

    @Transactional
    public DealEntity reject(String dealNo, String reason, CurrentUser user) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(CommonErrorCode.VALIDATION, "驳回理由必填");
        }
        DealEntity d = deals.findForUpdate(dealNo).orElseThrow(() ->
                new BusinessException(TreasuryErrorCode.DEAL_NOT_FOUND, "成交不存在: " + dealNo));
        if (d.getMakerId().equals(user.userId())) {
            throw new BusinessException(TreasuryErrorCode.MAKER_CHECKER_VIOLATION, "经办人不得复核自己的成交");
        }
        if (d.getStatus() != DealStatus.PENDING_REVIEW) {
            throw new BusinessException(TreasuryErrorCode.DEAL_NOT_PENDING, "成交状态不是待复核: " + d.getStatus());
        }
        d.setStatus(DealStatus.REJECTED);
        d.setCheckerId(user.userId());
        d.setCheckerName(user.name());
        d.setRejectReason(reason.trim());
        deals.save(d);
        audits.save(new DealAuditEntity(dealNo, user.userId(), user.name(), roleOf(user), "REJECT", d.getRejectReason()));
        events.rejected(d);
        return d;
    }

    @Transactional(readOnly = true)
    public DealView view(DealEntity d) {
        return DealView.of(d, audits.findByDealNoOrderByIdAsc(d.getDealNo()));
    }

    /**
     * 要素比对：除合同号外逐字段指纹比较；合同号仅当报价存储了合同号（规则触发）时才比较，
     * 否则提交方传入的合同号被忽略（与取价时的规范化一致，成交以报价存储值为准）。
     */
    static boolean sameElements(QuoteTerms submitted, QuoteTerms stored) {
        if (!submitted.withContractNo(null).fingerprint().equals(stored.withContractNo(null).fingerprint())) return false;
        return stored.contractNo() == null
                || (submitted.contractNo() != null && stored.contractNo().equals(submitted.contractNo().trim()));
    }

    private static String roleOf(CurrentUser u) {
        String r = u.primaryRole();
        return r == null ? "UNKNOWN" : r;
    }

    private static BusinessException blocked(CheckCode code, String msg, Map<String, Object> d) {
        return new BusinessException(TreasuryErrorCode.PRE_TRADE_BLOCKED, "成交前检查未通过",
                List.of(new CheckResult(code, CheckLevel.BLOCK, msg, d)));
    }
}
