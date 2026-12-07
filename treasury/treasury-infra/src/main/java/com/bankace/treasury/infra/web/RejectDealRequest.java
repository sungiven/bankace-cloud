package com.bankace.treasury.infra.web;

import jakarta.validation.constraints.NotBlank;

public record RejectDealRequest(@NotBlank String reason) {}
