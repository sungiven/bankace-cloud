package com.bankace.treasury.application.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bankace.common.error.BusinessException;
import com.bankace.treasury.application.InMemoryTreasury;
import com.bankace.treasury.domain.deal.DealStatus;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 批准用例（内存端口）：复检通过才按序 限额 → 记账 → 清算 → 成交 ACTIVE → booked 事件；否则一概不写、不发事件。 */
class DealBookingServiceTest {
    final InMemoryTreasury t = new InMemoryTreasury();

    @Test
    void approveCascadesInOrderAndPublishesBookedLast() {
        t.pendingDeal("FX-2026-1");

        BookingResult r = t.booking.approve("FX-2026-1", "  同意 ", InMemoryTreasury.user("U-checker", "liuyang",
                "RISK_MANAGER"));

        assertThat(r).isEqualTo(new BookingResult("FX-2026-1", 5, "MT300-FX-2026-1"));
        assertThat(t.log).containsExactly(
                "limit:consume:FX_ALL", "limit:consume:JPM_LDN", "limit:consume:SPOT",
                "journal:5",
                "position:EUR", "position:USD",
                "balance:USD", "balance:EUR",
                "nostro:EUR", "nostro:USD",
                "mt300:MT300-FX-2026-1",
                "deal:ACTIVE",
                "audit:APPROVE",
                "event:booked");
        // booked 事件看到的是已记账的成交
        assertThat(t.bookedEvents).singleElement()
                .satisfies(e -> assertThat(e).containsExactly("FX-2026-1", DealStatus.ACTIVE, 5, "MT300-FX-2026-1"));

        // 数值：限额 +usdEq、头寸/Nostro BUY base −N term +A、对手付 term 收 base
        assertThat(t.used("SPOT")).isEqualByComparingTo("4285000");
        assertThat(t.positions.get("EUR").amount()).isEqualByComparingTo("-1000000");
        assertThat(t.positions.get("USD").amount()).isEqualByComparingTo("1085400.00");
        assertThat(t.nostros.get("EUR").balance()).isEqualByComparingTo("19000000");
        assertThat(t.nostros.get("USD").balance()).isEqualByComparingTo("51085400.00");
        assertThat(t.balances.get("JPM_LDN/USD").balance()).isEqualByComparingTo("8914600.00");
        assertThat(t.mtMessages).singleElement().satisfies(m -> {
            assertThat(m.status()).isEqualTo("PENDING_SEND");
            assertThat(m.body()).contains(":82A:BKACKZKA", ":87A:CHASGB2L", ":32B:USD1085400,");
        });
        assertThat(t.deals.get("FX-2026-1").checkerName()).isEqualTo("liuyang");
        assertThat(t.audits).singleElement().satisfies(a -> {
            assertThat(a.role()).isEqualTo("RISK_MANAGER");
            assertThat(a.comment()).isEqualTo("同意");
        });
    }

    @Test
    void failedRecheckWritesNothingAndPublishesNothing() {
        t.pendingDeal("FX-2026-2");
        t.balances.put("JPM_LDN/USD", new com.bankace.treasury.domain.refdata.CounterpartyBalance("JPM_LDN", "USD",
                new BigDecimal("1000")));

        assertThatThrownBy(() -> t.booking.approve("FX-2026-2", null,
                InMemoryTreasury.user("U-checker", "liuyang", "RISK_MANAGER")))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> {
                    assertThat(((BusinessException) e).getCode().code()).isEqualTo("TRE-4221");
                    assertThat(String.valueOf(((BusinessException) e).getDetails())).contains("INSUFFICIENT_BALANCE");
                });

        assertThat(t.log).isEmpty();
        assertThat(t.bookedEvents).isEmpty();
        assertThat(t.deals.get("FX-2026-2").status()).isEqualTo(DealStatus.PENDING_REVIEW);
        assertThat(t.used("SPOT")).isEqualByComparingTo("3200000");
    }

    @Test
    void makerCannotApproveOwnDeal() {
        t.pendingDeal("FX-2026-3");
        assertThatThrownBy(() -> t.booking.approve("FX-2026-3", null,
                InMemoryTreasury.user("U-maker", "maker", "TRADER")))
                .satisfies(e -> assertThat(((BusinessException) e).getCode().code()).isEqualTo("TRE-4031"));
        assertThat(t.log).isEmpty();
    }

    @Test
    void approvingTwiceIsNotPendingAndBooksOnce() {
        t.pendingDeal("FX-2026-4");
        t.booking.approve("FX-2026-4", null, InMemoryTreasury.user("U-checker", "liuyang", null));
        int writes = t.log.size();

        assertThatThrownBy(() -> t.booking.approve("FX-2026-4", null,
                InMemoryTreasury.user("U-checker", "liuyang", null)))
                .satisfies(e -> assertThat(((BusinessException) e).getCode().code()).isEqualTo("TRE-4091"));
        assertThat(t.log).hasSize(writes);
        assertThat(t.bookedEvents).hasSize(1);
        assertThat(t.audits).extracting(a -> a.role()).isEqualTo(List.of("UNKNOWN"));
    }

    @Test
    void unknownDealIsNotFound() {
        assertThatThrownBy(() -> t.booking.approve("FX-2026-999", null,
                InMemoryTreasury.user("U-checker", "liuyang", null)))
                .satisfies(e -> assertThat(((BusinessException) e).getCode().code()).isEqualTo("TRE-4041"));
    }
}
