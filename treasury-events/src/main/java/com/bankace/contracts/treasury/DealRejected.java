package com.bankace.contracts.treasury;

import java.math.BigDecimal;

public record DealRejected(String dealNo, String pair, DealSide side, BigDecimal notional, BigDecimal clientRate,
        String counterpartyCode, String makerId, String checkerId, String reason) {}
