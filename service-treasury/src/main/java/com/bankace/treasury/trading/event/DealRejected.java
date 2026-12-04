package com.bankace.treasury.trading.event;

import com.bankace.treasury.pricing.Side;
import java.math.BigDecimal;

public record DealRejected(String dealNo, String pair, Side side, BigDecimal notional, BigDecimal clientRate,
        String counterpartyCode, String makerId, String checkerId, String reason) {}
