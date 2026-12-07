package com.bankace.treasury.application.deal;

import com.bankace.common.error.BusinessException;
import com.bankace.common.error.CommonErrorCode;
import com.bankace.common.security.CurrentUser;
import com.bankace.treasury.application.check.PreTradeChecker;
import com.bankace.treasury.application.port.DealAuditRepository;
import com.bankace.treasury.application.port.DealEventPort;
import com.bankace.treasury.application.port.DealNumberSequence;
import com.bankace.treasury.application.port.DealRepository;
import com.bankace.treasury.application.port.QuoteStore;
import com.bankace.treasury.application.port.TreasuryParameters;
import com.bankace.treasury.application.refdata.ReferenceDataService;
import com.bankace.treasury.domain.check.CheckCode;
import com.bankace.treasury.domain.check.CheckLevel;
import com.bankace.treasury.domain.check.CheckResult;
import com.bankace.treasury.domain.check.TreasuryErrorCode;
import com.bankace.treasury.domain.deal.Deal;
import com.bankace.treasury.domain.deal.DealActor;
import com.bankace.treasury.domain.deal.DealAudit;
import com.bankace.treasury.domain.deal.DealNo;
import com.bankace.treasury.domain.pricing.PricingResult;
import com.bankace.treasury.domain.quote.Quote;
import com.bankace.treasury.domain.quote.QuoteTerms;
import com.bankace.treasury.domain.refdata.CurrencyPair;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 用例：经办提交成交、复核驳回、成交详情。 */
@Service
public class DealService {
    private final QuoteStore quoteStore;
    private final PreTradeChecker checker;
    private final DealRepository deals;
    private final DealAuditRepository audits;
    private final DealNumberSequence numbers;
    private final DealEventPort events;
    private final ReferenceDataService refdata;
    private final TreasuryParameters params;

    public DealService(QuoteStore quoteStore, PreTradeChecker checker, DealRepository deals,
            DealAuditRepository audits, DealNumberSequence numbers, DealEventPort events,
            ReferenceDataService refdata, TreasuryParameters params) {
        this.quoteStore = quoteStore;
        this.checker = checker;
        this.deals = deals;
        this.audits = audits;
        this.numbers = numbers;
        this.events = events;
        this.refdata = refdata;
        this.params = params;
    }

    @Transactional
    public Deal submit(SubmitDealCommand in, CurrentUser user) {
        // 先非破坏性读取：可补救的错误（4222/4223）不消费报价；"单次有效"指一张报价只能成交一次，而非只能尝试一次。
        Quote q = quoteStore.peek(in.quoteId()).orElseThrow(() -> blocked(
                CheckCode.QUOTE_EXPIRED, "报价已过期或已被使用", Map.of("quoteId", in.quoteId())));
        QuoteTerms sr = q.request();
        PricingResult p = q.pricing();
        if (!sameElements(in.terms(), sr) || in.clientRate().compareTo(p.clientRate()) != 0) {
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
        LocalDate businessDate = params.businessDate();
        DealActor maker = DealActors.of(user);
        Deal d = Deal.submit(DealNo.of(businessDate.getYear(), numbers.next()), sr, p, cp, businessDate, in.book(),
                in.deviationReason(), maker, Instant.now());
        deals.insert(d);
        audits.append(DealAudit.of(d.dealNo(), maker, DealAudit.SUBMIT, d.deviationReason()));
        events.submitted(d);
        return d;
    }

    @Transactional
    public Deal reject(String dealNo, String reason, CurrentUser user) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(CommonErrorCode.VALIDATION, "驳回理由必填");
        }
        Deal d = deals.findForUpdate(dealNo).orElseThrow(() ->
                new BusinessException(TreasuryErrorCode.DEAL_NOT_FOUND, "成交不存在: " + dealNo));
        DealActor checker = DealActors.of(user);
        d.reject(checker, reason);
        deals.save(d);
        audits.append(DealAudit.of(dealNo, checker, DealAudit.REJECT, d.rejectReason()));
        events.rejected(d);
        return d;
    }

    @Transactional(readOnly = true)
    public DealDetails details(Deal d) {
        return new DealDetails(d, audits.findByDealNo(d.dealNo()));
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

    private static BusinessException blocked(CheckCode code, String msg, Map<String, Object> d) {
        return new BusinessException(TreasuryErrorCode.PRE_TRADE_BLOCKED, "成交前检查未通过",
                List.of(new CheckResult(code, CheckLevel.BLOCK, msg, d)));
    }
}
