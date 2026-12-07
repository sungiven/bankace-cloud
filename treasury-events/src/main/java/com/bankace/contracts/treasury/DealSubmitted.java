package com.bankace.contracts.treasury;

import java.math.BigDecimal;

public record DealSubmitted(String dealNo, String pair, DealSide side, BigDecimal notional, BigDecimal clientRate,
        String counterpartyCode, String makerId) {}
