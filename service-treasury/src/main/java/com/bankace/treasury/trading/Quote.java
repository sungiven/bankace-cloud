package com.bankace.treasury.trading;

import com.bankace.treasury.pricing.PricingResult;
import java.time.Instant;
import java.util.List;

public record Quote(String quoteId, QuoteRequest request, PricingResult pricing, List<CheckResult> checks,
        Instant expiresAt) {}
