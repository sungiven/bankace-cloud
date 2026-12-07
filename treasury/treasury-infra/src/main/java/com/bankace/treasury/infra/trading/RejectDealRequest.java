package com.bankace.treasury.infra.trading;

import jakarta.validation.constraints.NotBlank;

public record RejectDealRequest(@NotBlank String reason) {}
