package com.bankace.compliance.domain.monitoring;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 规则评估所需的成交事实（已落库流水的只读视图）。 */
public record TxnFacts(Long id, String sourceRef, String subjectCode, LocalDate tradeDate,
                       BigDecimal notional, BigDecimal usdAmount) {}
