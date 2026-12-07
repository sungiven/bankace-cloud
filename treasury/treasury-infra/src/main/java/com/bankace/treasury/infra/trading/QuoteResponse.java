package com.bankace.treasury.infra.trading;

import com.bankace.treasury.infra.pricing.Side;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record QuoteResponse(String quoteId, String pair, Side side, BigDecimal notional, BigDecimal mid,
        BigDecimal bid, BigDecimal offer, BigDecimal effectiveSpread, BigDecimal clientRate,
        BigDecimal counterAmount, BigDecimal spreadIncome, BigDecimal deviationPct, BigDecimal usdEquivalent,
        List<CheckResult> checks, Instant expiresAt) {}
