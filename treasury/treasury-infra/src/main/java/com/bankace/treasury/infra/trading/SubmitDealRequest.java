package com.bankace.treasury.infra.trading;

import com.bankace.treasury.infra.web.QuoteRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record SubmitDealRequest(@NotBlank String quoteId, @Valid @NotNull QuoteRequest request,
        @NotNull BigDecimal clientRate, @NotBlank String book, String deviationReason, boolean acknowledgeWarnings) {}
