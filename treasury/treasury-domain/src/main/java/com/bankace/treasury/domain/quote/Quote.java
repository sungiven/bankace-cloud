package com.bankace.treasury.domain.quote;

import com.bankace.treasury.domain.check.CheckResult;
import com.bankace.treasury.domain.pricing.PricingResult;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * 已锁价报价（单次有效）。组件名即报价存储的 JSON 字段名（quoteId / request / pricing / checks / expiresAt），不得改名。
 */
public record Quote(String quoteId, QuoteTerms request, PricingResult pricing, List<CheckResult> checks,
        Instant expiresAt) {
    /** 报价有效期。 */
    public static final Duration TTL = Duration.ofSeconds(30);
}
