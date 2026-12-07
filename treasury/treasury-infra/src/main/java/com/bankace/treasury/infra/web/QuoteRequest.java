package com.bankace.treasury.infra.web;

import com.bankace.treasury.domain.pricing.Side;
import com.bankace.treasury.domain.pricing.SpreadMethod;
import com.bankace.treasury.domain.quote.QuoteTerms;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 取价请求报文（也作为成交提交报文中的 request 部分）；校验后转为领域要素 {@link QuoteTerms}。 */
public record QuoteRequest(@NotBlank String pair, @NotNull Side side, @NotNull BigDecimal notional,
        @NotNull SpreadMethod spreadMethod, @NotNull @DecimalMin("0") BigDecimal spreadValue,
        @NotBlank String counterpartyCode,
        @NotNull LocalDate valueDate, String contractNo) {

    public QuoteTerms toTerms() {
        return new QuoteTerms(pair, side, notional, spreadMethod, spreadValue, counterpartyCode, valueDate, contractNo);
    }
}
