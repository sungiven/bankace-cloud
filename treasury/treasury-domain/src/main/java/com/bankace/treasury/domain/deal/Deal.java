package com.bankace.treasury.domain.deal;

import com.bankace.common.error.BusinessException;
import com.bankace.treasury.domain.check.TreasuryErrorCode;
import com.bankace.treasury.domain.pricing.PricingResult;
import com.bankace.treasury.domain.pricing.Side;
import com.bankace.treasury.domain.pricing.SpreadMethod;
import com.bankace.treasury.domain.quote.QuoteTerms;
import com.bankace.treasury.domain.refdata.CurrencyPair;
import com.bankace.treasury.domain.refdata.FxSettlement;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

/**
 * 成交聚合（即期外汇）。要素与价格在提交时由报价锁定（{@link #terms()}、{@link #pricing()}），之后不变；
 * 状态机 PENDING_REVIEW →（{@link #approve}）ACTIVE /（{@link #reject}）REJECTED，复核人不得为制单人。
 */
public final class Deal {
    public static final String PRODUCT_SPOT = "SPOT";
    public static final String SCREENING_NOT_PERFORMED = "NOT_PERFORMED";

    private final String dealNo;
    private final String product;
    private final QuoteTerms terms;
    private final PricingResult pricing;
    private final String baseCcy;
    private final String termCcy;
    private final LocalDate tradeDate;
    private final String book;
    private final String deviationReason;
    private final String screeningResult;
    private final String makerId;
    private final String makerName;
    private final Instant createdAt;
    private DealStatus status;
    private String checkerId;
    private String checkerName;
    private Instant approvedAt;
    private String rejectReason;

    private Deal(String dealNo, String product, QuoteTerms terms, PricingResult pricing, String baseCcy,
            String termCcy, LocalDate tradeDate, String book, String deviationReason, String screeningResult,
            DealStatus status, String makerId, String makerName, String checkerId, String checkerName,
            Instant approvedAt, String rejectReason, Instant createdAt) {
        this.dealNo = Objects.requireNonNull(dealNo, "dealNo");
        this.product = product;
        this.terms = Objects.requireNonNull(terms, "terms");
        this.pricing = Objects.requireNonNull(pricing, "pricing");
        this.baseCcy = baseCcy;
        this.termCcy = termCcy;
        this.tradeDate = tradeDate;
        this.book = book;
        this.deviationReason = deviationReason;
        this.screeningResult = screeningResult;
        this.status = status;
        this.makerId = makerId;
        this.makerName = makerName;
        this.checkerId = checkerId;
        this.checkerName = checkerName;
        this.approvedAt = approvedAt;
        this.rejectReason = rejectReason;
        this.createdAt = createdAt;
    }

    /**
     * 经办提交：以报价锁定的要素与价格新建待复核成交。偏离理由空白视为未填（null），否则去首尾空白；
     * 合同号取报价存储值。
     */
    public static Deal submit(String dealNo, QuoteTerms terms, PricingResult pricing, CurrencyPair pair,
            LocalDate tradeDate, String book, String deviationReason, DealActor maker, Instant createdAt) {
        String reason = deviationReason == null || deviationReason.isBlank() ? null : deviationReason.trim();
        return new Deal(dealNo, PRODUCT_SPOT, terms, pricing, pair.baseCcy(), pair.termCcy(), tradeDate, book, reason,
                SCREENING_NOT_PERFORMED, DealStatus.PENDING_REVIEW, maker.userId(), maker.name(), null, null, null,
                null, createdAt);
    }

    /** 由持久化状态重建。 */
    public static Deal restore(String dealNo, String product, QuoteTerms terms, PricingResult pricing, String baseCcy,
            String termCcy, LocalDate tradeDate, String book, String deviationReason, String screeningResult,
            DealStatus status, String makerId, String makerName, String checkerId, String checkerName,
            Instant approvedAt, String rejectReason, Instant createdAt) {
        return new Deal(dealNo, product, terms, pricing, baseCcy, termCcy, tradeDate, book, deviationReason,
                screeningResult, status, makerId, makerName, checkerId, checkerName, approvedAt, rejectReason,
                createdAt);
    }

    /** 批准前置校验（先状态、后制单人）：非待复核 → TRE-4091；复核人即制单人 → TRE-4031。 */
    public void ensureApprovableBy(String checkerUserId) {
        requirePending();
        requireNotMaker(checkerUserId);
    }

    /** 批准记账完成：置 ACTIVE 并记复核人与批准时刻（校验同 {@link #ensureApprovableBy}）。 */
    public void approve(DealActor checker, Instant at) {
        ensureApprovableBy(checker.userId());
        this.status = DealStatus.ACTIVE;
        this.checkerId = checker.userId();
        this.checkerName = checker.name();
        this.approvedAt = at;
    }

    /** 驳回（先制单人、后状态）：复核人即制单人 → TRE-4031；非待复核 → TRE-4091。理由去首尾空白。 */
    public void reject(DealActor checker, String reason) {
        requireNotMaker(checker.userId());
        requirePending();
        this.status = DealStatus.REJECTED;
        this.checkerId = checker.userId();
        this.checkerName = checker.name();
        this.rejectReason = reason.trim();
    }

    private void requirePending() {
        if (status != DealStatus.PENDING_REVIEW) {
            throw new BusinessException(TreasuryErrorCode.DEAL_NOT_PENDING, "成交状态不是待复核: " + status);
        }
    }

    private void requireNotMaker(String userId) {
        if (makerId.equals(userId)) {
            throw new BusinessException(TreasuryErrorCode.MAKER_CHECKER_VIOLATION, "经办人不得复核自己的成交");
        }
    }

    /** 对手结算余额影响（付/收币种与金额）。 */
    public FxSettlement settlement() {
        return new FxSettlement(counterpartyCode(), side(), baseCcy, termCcy, notional(), counterAmount());
    }

    /** 合同 + 成交号组成的分录摘要：无合同时只有成交号。 */
    public String memo() {
        return contractNo() == null ? dealNo : dealNo + " · " + contractNo();
    }

    public QuoteTerms terms() { return terms; }
    public PricingResult pricing() { return pricing; }

    public String dealNo() { return dealNo; }
    public String product() { return product; }
    public Side side() { return terms.side(); }
    public String pair() { return terms.pair(); }
    public String baseCcy() { return baseCcy; }
    public String termCcy() { return termCcy; }
    public BigDecimal notional() { return terms.notional(); }
    public BigDecimal mid() { return pricing.mid(); }
    public BigDecimal bid() { return pricing.bid(); }
    public BigDecimal offer() { return pricing.offer(); }
    public SpreadMethod spreadMethod() { return terms.spreadMethod(); }
    public BigDecimal spreadValue() { return terms.spreadValue(); }
    public BigDecimal effectiveSpread() { return pricing.effectiveSpread(); }
    public BigDecimal clientRate() { return pricing.clientRate(); }
    public BigDecimal counterAmount() { return pricing.counterAmount(); }
    public BigDecimal spreadIncome() { return pricing.spreadIncome(); }
    public BigDecimal deviationPct() { return pricing.deviationPct(); }
    public BigDecimal usdEquivalent() { return pricing.usdEquivalent(); }
    public String counterpartyCode() { return terms.counterpartyCode(); }
    public LocalDate tradeDate() { return tradeDate; }
    public LocalDate valueDate() { return terms.valueDate(); }
    public String book() { return book; }
    public String contractNo() { return terms.contractNo(); }
    public String deviationReason() { return deviationReason; }
    public String screeningResult() { return screeningResult; }
    public DealStatus status() { return status; }
    public String makerId() { return makerId; }
    public String makerName() { return makerName; }
    public String checkerId() { return checkerId; }
    public String checkerName() { return checkerName; }
    public Instant approvedAt() { return approvedAt; }
    public String rejectReason() { return rejectReason; }
    public Instant createdAt() { return createdAt; }
}
