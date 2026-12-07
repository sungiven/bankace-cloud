package com.bankace.compliance.domain.monitoring;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** 监控流水：每笔被监控的成交一条（sourceRef 唯一）。id 在落库前为 null。 */
public record MonitoredTxn(Long id, String sourceRef, String sourceType, String subjectCode, LocalDate tradeDate,
                           String product, String side, String pair, BigDecimal notional, String notionalCcy,
                           BigDecimal usdAmount, LocalDate valueDate, String eventId, Instant receivedAt) {
    public static final String SOURCE_FX_DEAL = "FX_DEAL";

    /** 规则评估所需的事实视图。 */
    public TxnFacts toFacts() {
        return new TxnFacts(id, sourceRef, subjectCode, tradeDate, notional, usdAmount);
    }
}
