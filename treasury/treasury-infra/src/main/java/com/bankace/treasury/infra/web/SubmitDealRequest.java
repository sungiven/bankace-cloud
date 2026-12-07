package com.bankace.treasury.infra.web;

import com.bankace.treasury.application.deal.SubmitDealCommand;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record SubmitDealRequest(@NotBlank String quoteId, @Valid @NotNull QuoteRequest request,
        @NotNull BigDecimal clientRate, @NotBlank String book, String deviationReason, boolean acknowledgeWarnings) {

    public SubmitDealCommand toCommand() {
        return new SubmitDealCommand(quoteId, request.toTerms(), clientRate, book, deviationReason,
                acknowledgeWarnings);
    }
}
