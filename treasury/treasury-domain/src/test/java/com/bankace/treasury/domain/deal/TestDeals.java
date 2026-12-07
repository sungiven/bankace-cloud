package com.bankace.treasury.domain.deal;

import com.bankace.treasury.domain.pricing.PricingResult;
import com.bankace.treasury.domain.pricing.Side;
import com.bankace.treasury.domain.pricing.SpreadMethod;
import com.bankace.treasury.domain.quote.QuoteTerms;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** 领域单测用的成交样本（名义 1,000,000，业务日 2026-11-11，起息 2026-11-13）。 */
public final class TestDeals {
    private TestDeals() {}

    public static Deal deal(String dealNo, Side side, String pair, String baseCcy, String termCcy, String rate,
            String counter, String spread, String contractNo, DealStatus status, String makerId) {
        QuoteTerms terms = new QuoteTerms(pair, side, new BigDecimal("1000000.00"), SpreadMethod.PIPS,
                new BigDecimal("2"), "CITI_FX", LocalDate.of(2026, 11, 13), contractNo);
        PricingResult pricing = new PricingResult(new BigDecimal("1.08520000"), new BigDecimal("1.08500000"),
                new BigDecimal("1.08540000"), new BigDecimal("0.00020000"), new BigDecimal(rate),
                new BigDecimal(counter), new BigDecimal(spread), new BigDecimal("0.0184"),
                new BigDecimal("1085000.00"));
        return Deal.restore(dealNo, Deal.PRODUCT_SPOT, terms, pricing, baseCcy, termCcy, LocalDate.of(2026, 11, 11),
                "FX-SPOT", null, Deal.SCREENING_NOT_PERFORMED, status, makerId, "maker", null, null, null, null,
                Instant.parse("2026-11-11T02:00:00Z"));
    }

    public static Deal eurUsd(Side side, String rate, String counter, String spread, String contractNo) {
        return deal("FX-2026-000001", side, "EUR/USD", "EUR", "USD", rate, counter, spread, contractNo,
                DealStatus.PENDING_REVIEW, "U-maker");
    }

    public static Deal pending(String makerId) {
        return deal("FX-2026-000001", Side.BUY, "EUR/USD", "EUR", "USD", "1.08540000", "1085400.00", "200.00", null,
                DealStatus.PENDING_REVIEW, makerId);
    }
}
