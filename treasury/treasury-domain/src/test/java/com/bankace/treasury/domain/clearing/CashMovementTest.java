package com.bankace.treasury.domain.clearing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.bankace.treasury.domain.deal.DealStatus;
import com.bankace.treasury.domain.deal.TestDeals;
import com.bankace.treasury.domain.pricing.Side;
import org.junit.jupiter.api.Test;

class CashMovementTest {
    @Test
    void buyShortsBaseAndLongsTerm() {
        assertThat(CashMovement.of(TestDeals.eurUsd(Side.BUY, "1.08540000", "1085400.00", "200.00", null)))
                .extracting(CashMovement::currency, m -> m.delta().toPlainString())
                .containsExactly(tuple("EUR", "-1000000.00"), tuple("USD", "1085400.00"));
    }

    @Test
    void sellMirrors() {
        assertThat(CashMovement.of(TestDeals.eurUsd(Side.SELL, "1.08460000", "1084600.00", "200.00", null)))
                .extracting(CashMovement::currency, m -> m.delta().toPlainString())
                .containsExactly(tuple("EUR", "1000000.00"), tuple("USD", "-1084600.00"));
    }

    @Test
    void lockOrderIsCurrencyAscending() {
        assertThat(CashMovement.lockOrder(TestDeals.deal("FX-1", Side.BUY, "USD/KZT", "USD", "KZT", "476", "476000000",
                "0", null, DealStatus.PENDING_REVIEW, "U-1"))).containsExactly("KZT", "USD");
    }
}
