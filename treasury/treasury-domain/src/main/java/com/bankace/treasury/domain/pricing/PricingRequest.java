package com.bankace.treasury.domain.pricing;

import java.math.BigDecimal;

public record PricingRequest(String baseCcy, String termCcy, BigDecimal mid, BigDecimal pip, int oneSidePips,
        Side side, BigDecimal notional, SpreadMethod method, BigDecimal spreadValue, BigDecimal baseUsdPer) {}
