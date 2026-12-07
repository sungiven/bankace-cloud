package com.bankace.treasury.infra.trading;

import com.bankace.treasury.infra.pricing.PricingResult;
import java.time.Instant;
import java.util.List;

public record Quote(String quoteId, QuoteRequest request, PricingResult pricing, List<CheckResult> checks,
        Instant expiresAt) {}
