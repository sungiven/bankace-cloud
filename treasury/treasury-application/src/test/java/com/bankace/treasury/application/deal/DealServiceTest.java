package com.bankace.treasury.application.deal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bankace.common.error.BusinessException;
import com.bankace.treasury.application.InMemoryTreasury;
import com.bankace.treasury.domain.deal.Deal;
import com.bankace.treasury.domain.deal.DealStatus;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** 提交 / 驳回用例（内存端口）。 */
class DealServiceTest {
    final InMemoryTreasury t = new InMemoryTreasury();

    @Test
    void submitConsumesQuoteAndPublishesSubmittedAfterInsert() {
        t.quote("Q-1");
        Deal d = t.dealService.submit(new SubmitDealCommand("Q-1", InMemoryTreasury.terms(),
                new BigDecimal("1.0854"), "FX-SPOT", " ", true), InMemoryTreasury.user("U-maker", "chenming", "TRADER"));

        assertThat(d.dealNo()).isEqualTo("FX-2026-42");
        assertThat(d.status()).isEqualTo(DealStatus.PENDING_REVIEW);
        assertThat(d.tradeDate()).isEqualTo(InMemoryTreasury.BUSINESS_DATE);
        assertThat(d.makerName()).isEqualTo("chenming");
        assertThat(d.deviationReason()).isNull();
        assertThat(t.quotes).doesNotContainKey("Q-1");
        assertThat(t.log).containsExactly("deal:insert:PENDING_REVIEW", "audit:SUBMIT", "event:submitted");
        assertThat(t.audits).singleElement().satisfies(a -> assertThat(a.role()).isEqualTo("TRADER"));
    }

    @Test
    void submitWithMismatchedClientRateVoidsQuoteAndWritesNothing() {
        t.quote("Q-2");
        assertThatThrownBy(() -> t.dealService.submit(new SubmitDealCommand("Q-2",
                InMemoryTreasury.terms(), new BigDecimal("1.0855"), "FX-SPOT", null, true),
                InMemoryTreasury.user("U-maker", "chenming", "TRADER")))
                .satisfies(e -> {
                    assertThat(((BusinessException) e).getCode().code()).isEqualTo("TRE-4221");
                    assertThat(String.valueOf(((BusinessException) e).getDetails())).contains("QUOTE_MISMATCH");
                });
        assertThat(t.quotes).doesNotContainKey("Q-2");
        assertThat(t.log).isEmpty();
    }

    @Test
    void rejectPublishesRejectedWithRejectedDeal() {
        t.pendingDeal("FX-2026-5");

        Deal d = t.dealService.reject("FX-2026-5", "  价格不合适 ", InMemoryTreasury.user("U-checker", "liuyang",
                "RISK_MANAGER"));

        assertThat(d.status()).isEqualTo(DealStatus.REJECTED);
        assertThat(d.rejectReason()).isEqualTo("价格不合适");
        assertThat(t.log).containsExactly("deal:REJECTED", "audit:REJECT", "event:rejected:REJECTED");
        assertThat(t.audits).singleElement().satisfies(a -> assertThat(a.comment()).isEqualTo("价格不合适"));
        assertThat(t.bookedEvents).isEmpty();
    }

    @Test
    void rejectWithoutReasonOrByMakerChangesNothing() {
        t.pendingDeal("FX-2026-6");
        assertThatThrownBy(() -> t.dealService.reject("FX-2026-6", " ",
                InMemoryTreasury.user("U-checker", "liuyang", null)))
                .satisfies(e -> assertThat(((BusinessException) e).getCode().code()).isEqualTo("COM-4000"));
        assertThatThrownBy(() -> t.dealService.reject("FX-2026-6", "x",
                InMemoryTreasury.user("U-maker", "maker", null)))
                .satisfies(e -> assertThat(((BusinessException) e).getCode().code()).isEqualTo("TRE-4031"));
        assertThat(t.log).isEmpty();
        assertThat(t.deals.get("FX-2026-6").status()).isEqualTo(DealStatus.PENDING_REVIEW);
    }
}
