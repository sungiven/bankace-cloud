package com.bankace.treasury.domain.pricing;

import java.math.BigDecimal;

public record PricingResult(BigDecimal mid, BigDecimal bid, BigDecimal offer, BigDecimal effectiveSpread,
        BigDecimal clientRate, BigDecimal counterAmount, BigDecimal spreadIncome, BigDecimal deviationPct,
        BigDecimal usdEquivalent) {}
