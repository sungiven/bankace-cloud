package com.bankace.treasury.domain.pricing;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class PricingEngineTest {
    private final PricingEngine engine = new PricingEngine();

    PricingRequest eurusd(Side s, SpreadMethod m, String v) {
        return new PricingRequest("EUR", "USD", new BigDecimal("1.0850"), new BigDecimal("0.0001"), 2, s,
                new BigDecimal("1000000"), m, new BigDecimal(v), new BigDecimal("1.085"));
    }

    @Test
    void case1BuyPipsMatchesSpec() {
        var r = engine.price(eurusd(Side.BUY, SpreadMethod.PIPS, "2"));
        assertThat(r.bid()).isEqualByComparingTo("1.0848");
        assertThat(r.offer()).isEqualByComparingTo("1.0852");
        assertThat(r.effectiveSpread()).isEqualByComparingTo("0.0002");
        assertThat(r.clientRate()).isEqualByComparingTo("1.0854");
        assertThat(r.counterAmount()).isEqualByComparingTo("1085400.00");
        assertThat(r.spreadIncome()).isEqualByComparingTo("200.00");
        assertThat(r.usdEquivalent()).isEqualByComparingTo("1085000.00");
        assertThat(r.deviationPct()).isEqualByComparingTo("0.0369");
    }

    @Test
    void sellUsesBidMinusSpread() {
        var r = engine.price(eurusd(Side.SELL, SpreadMethod.PIPS, "2"));
        assertThat(r.clientRate()).isEqualByComparingTo("1.0846");
        assertThat(r.counterAmount()).isEqualByComparingTo("1084600.00");
        assertThat(r.spreadIncome()).isEqualByComparingTo("200.00");
    }

    @Test
    void percentMethod() {
        var r = engine.price(eurusd(Side.BUY, SpreadMethod.PERCENT, "0.02"));
        assertThat(r.effectiveSpread()).isEqualByComparingTo("0.000217");
        assertThat(r.clientRate()).isEqualByComparingTo("1.085417");
    }

    @Test
    void usdBasePairUsesNotionalAsUsdEquivalent() {
        var req = new PricingRequest("USD", "KZT", new BigDecimal("500.00"), new BigDecimal("0.01"), 2, Side.BUY,
                new BigDecimal("100000"), SpreadMethod.PIPS, new BigDecimal("2"), BigDecimal.ONE);
        assertThat(engine.price(req).usdEquivalent()).isEqualByComparingTo("100000.00");
    }

    @Test
    void negativeSpreadIsRejected() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> engine.price(eurusd(Side.BUY, SpreadMethod.PIPS, "-5")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("点差收入不得为负");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> engine.price(eurusd(Side.SELL, SpreadMethod.PERCENT, "-0.01")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(engine.price(eurusd(Side.BUY, SpreadMethod.PIPS, "0")).spreadIncome()).isEqualByComparingTo("0");
    }

    @Test
    void zeroNotionalDoesNotCrash() {
        var req = eurusd(Side.BUY, SpreadMethod.PIPS, "2");
        var r = engine.price(new PricingRequest(req.baseCcy(), req.termCcy(), req.mid(), req.pip(),
                req.oneSidePips(), req.side(), BigDecimal.ZERO, req.method(), req.spreadValue(), req.baseUsdPer()));
        assertThat(r.counterAmount()).isEqualByComparingTo("0");
    }
}
