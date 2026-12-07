package com.bankace.treasury.application.quote;

import com.bankace.treasury.domain.check.CheckResult;
import com.bankace.treasury.domain.pricing.PricingResult;
import com.bankace.treasury.domain.quote.QuoteTerms;
import java.time.Instant;
import java.util.List;

/**
 * 取价结果。
 *
 * @param quoteId 报价号；存在 BLOCK 时为 null（未落报价）
 * @param request 调用方提交的原始要素（未经合同号规范化）
 */
public record QuoteResult(String quoteId, QuoteTerms request, PricingResult pricing, List<CheckResult> checks,
        Instant expiresAt) {}
