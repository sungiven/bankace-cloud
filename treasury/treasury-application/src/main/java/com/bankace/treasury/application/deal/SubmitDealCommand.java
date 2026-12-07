package com.bankace.treasury.application.deal;

import com.bankace.treasury.domain.quote.QuoteTerms;
import java.math.BigDecimal;

/** 提交成交：引用的报价号、提交方声明的要素与客户价、账簿、偏离理由、是否已确认警告。 */
public record SubmitDealCommand(String quoteId, QuoteTerms terms, BigDecimal clientRate, String book,
        String deviationReason, boolean acknowledgeWarnings) {}
