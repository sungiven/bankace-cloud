package com.bankace.treasury.domain.accounting;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 会计分录一行。{@code dc} 为 "D"（借）/ "C"（贷）；lineNo 在同一成交内从 1 连续编号。 */
public record JournalEntry(String dealNo, int lineNo, LocalDate entryDate, String accountCode, String accountName,
        String currency, String dc, BigDecimal amount, String memo) {}
