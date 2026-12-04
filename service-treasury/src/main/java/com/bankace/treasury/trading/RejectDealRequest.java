package com.bankace.treasury.trading;

import jakarta.validation.constraints.NotBlank;

public record RejectDealRequest(@NotBlank String reason) {}
