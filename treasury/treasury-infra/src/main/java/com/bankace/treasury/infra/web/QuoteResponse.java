package com.bankace.treasury.infra.web;

import com.bankace.treasury.application.quote.QuoteResult;
import com.bankace.treasury.domain.check.CheckResult;
import com.bankace.treasury.domain.pricing.PricingResult;
import com.bankace.treasury.domain.pricing.Side;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record QuoteResponse(String quoteId, String pair, Side side, BigDecimal notional, BigDecimal mid,
        BigDecimal bid, BigDecimal offer, BigDecimal effectiveSpread, BigDecimal clientRate,
        BigDecimal counterAmount, BigDecimal spreadIncome, BigDecimal deviationPct, BigDecimal usdEquivalent,
        List<CheckResult> checks, Instant expiresAt) {

    static QuoteResponse of(QuoteResult r) {
        PricingResult p = r.pricing();
        return new QuoteResponse(r.quoteId(), r.request().pair(), r.request().side(), r.request().notional(),
                p.mid(), p.bid(), p.offer(), p.effectiveSpread(), p.clientRate(), p.counterAmount(),
                p.spreadIncome(), p.deviationPct(), p.usdEquivalent(), r.checks(), r.expiresAt());
    }
}
