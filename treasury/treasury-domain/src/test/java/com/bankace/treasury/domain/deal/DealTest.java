package com.bankace.treasury.domain.deal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bankace.common.error.BusinessException;
import com.bankace.treasury.domain.pricing.PricingResult;
import com.bankace.treasury.domain.pricing.Side;
import com.bankace.treasury.domain.pricing.SpreadMethod;
import com.bankace.treasury.domain.quote.QuoteTerms;
import com.bankace.treasury.domain.refdata.CurrencyPair;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** 成交状态机：PENDING_REVIEW →（批准）ACTIVE /（驳回）REJECTED；复核人不得为制单人。 */
class DealTest {
    static final DealActor MAKER = new DealActor("U-chenming", "chenming", "TRADER");
    static final DealActor CHECKER = new DealActor("U-liuyang", "liuyang", "RISK_MANAGER");
    static final Instant AT = Instant.parse("2026-11-11T03:00:00Z");

    static void assertCode(Executable r, String code) {
        assertThatThrownBy(r::execute).isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getCode().code()).isEqualTo(code));
    }

    @Test
    void submitBuildsPendingSpotDealFromQuote() {
        QuoteTerms terms = new QuoteTerms("EUR/USD", Side.BUY, new BigDecimal("1000000"), SpreadMethod.PIPS,
                new BigDecimal("2"), "CITI_FX", LocalDate.of(2026, 11, 13), "SVC-2026-331");
        PricingResult p = new PricingResult(new BigDecimal("1.0852"), new BigDecimal("1.0850"),
                new BigDecimal("1.0854"), new BigDecimal("0.0002"), new BigDecimal("1.0854"),
                new BigDecimal("1085400.00"), new BigDecimal("200.00"), new BigDecimal("0.0184"),
                new BigDecimal("1085000.00"));
        CurrencyPair pair = new CurrencyPair("EUR/USD", "EUR", "USD", new BigDecimal("1.0852"),
                new BigDecimal("0.0001"), 2);

        Deal d = Deal.submit("FX-2026-7", terms, p, pair, LocalDate.of(2026, 11, 11), "FX-SPOT", "  客户议价 ",
                MAKER, AT);

        assertThat(d.status()).isEqualTo(DealStatus.PENDING_REVIEW);
        assertThat(d.product()).isEqualTo("SPOT");
        assertThat(d.screeningResult()).isEqualTo("NOT_PERFORMED");
        assertThat(d.baseCcy()).isEqualTo("EUR");
        assertThat(d.termCcy()).isEqualTo("USD");
        assertThat(d.deviationReason()).isEqualTo("客户议价");
        assertThat(d.makerId()).isEqualTo("U-chenming");
        assertThat(d.makerName()).isEqualTo("chenming");
        assertThat(d.createdAt()).isEqualTo(AT);
        assertThat(d.terms()).isEqualTo(terms);
        assertThat(d.pricing()).isEqualTo(p);
        assertThat(Deal.submit("FX-2026-8", terms, p, pair, LocalDate.of(2026, 11, 11), "FX-SPOT", " ", MAKER, AT)
                .deviationReason()).isNull();
    }

    @Test
    void pendingDealCanBeApproved() {
        Deal d = TestDeals.pending(MAKER.userId());
        d.approve(CHECKER, AT);
        assertThat(d.status()).isEqualTo(DealStatus.ACTIVE);
        assertThat(d.checkerId()).isEqualTo("U-liuyang");
        assertThat(d.checkerName()).isEqualTo("liuyang");
        assertThat(d.approvedAt()).isEqualTo(AT);
    }

    @Test
    void pendingDealCanBeRejected() {
        Deal d = TestDeals.pending(MAKER.userId());
        d.reject(CHECKER, "  价格不合适 ");
        assertThat(d.status()).isEqualTo(DealStatus.REJECTED);
        assertThat(d.checkerId()).isEqualTo("U-liuyang");
        assertThat(d.checkerName()).isEqualTo("liuyang");
        assertThat(d.rejectReason()).isEqualTo("价格不合适");
        assertThat(d.approvedAt()).isNull();
    }

    @Test
    void approvingBookedDealIsNotPending() {
        Deal d = TestDeals.pending(MAKER.userId());
        d.approve(CHECKER, AT);
        assertCode(() -> d.approve(CHECKER, AT), "TRE-4091");
        assertCode(() -> d.reject(CHECKER, "x"), "TRE-4091");
    }

    @Test
    void rejectedDealCannotBeApproved() {
        Deal d = TestDeals.pending(MAKER.userId());
        d.reject(CHECKER, "x");
        assertCode(() -> d.ensureApprovableBy(CHECKER.userId()), "TRE-4091");
        assertThat(d.status()).isEqualTo(DealStatus.REJECTED);
    }

    @Test
    void makerCannotApproveOrRejectOwnDeal() {
        Deal d = TestDeals.pending(MAKER.userId());
        assertCode(() -> d.approve(MAKER, AT), "TRE-4031");
        assertCode(() -> d.reject(MAKER, "x"), "TRE-4031");
        assertThat(d.status()).isEqualTo(DealStatus.PENDING_REVIEW);
        assertThat(d.checkerId()).isNull();
    }

    @Test
    void checkOrderMatchesOriginal() {
        // 批准：先状态后制单人；驳回：先制单人后状态（与原 DealBookingService / DealService 一致）
        Deal d = TestDeals.pending(MAKER.userId());
        d.approve(CHECKER, AT);
        assertCode(() -> d.ensureApprovableBy(MAKER.userId()), "TRE-4091");
        assertCode(() -> d.reject(MAKER, "x"), "TRE-4031");
    }

    @Test
    void settlementAndRecheckInputsComeFromStoredFields() {
        Deal d = TestDeals.pending(MAKER.userId());
        assertThat(d.settlement().payCcy()).isEqualTo("USD");
        assertThat(d.settlement().payAmount()).isEqualByComparingTo("1085400.00");
        assertThat(d.terms().counterpartyCode()).isEqualTo("CITI_FX");
        assertThat(d.pricing().usdEquivalent()).isEqualByComparingTo("1085000.00");
    }
}
