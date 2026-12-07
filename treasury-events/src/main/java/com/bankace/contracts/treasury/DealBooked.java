package com.bankace.contracts.treasury;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record DealBooked(String dealNo, String product, DealSide side, String pair, BigDecimal notional,
        BigDecimal clientRate, BigDecimal counterAmount, BigDecimal spreadIncome, BigDecimal usdEquivalent,
        String counterpartyCode, LocalDate tradeDate, LocalDate valueDate, String book, String contractNo,
        String makerId, String checkerId, Instant approvedAt, int journalLines, String mt300Ref) {}
