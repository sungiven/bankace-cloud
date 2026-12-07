package com.bankace.compliance.infra.persistence;

import com.bankace.compliance.domain.monitoring.MonitoredTxn;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** 监控流水表映射：每笔被监控的成交一行（{@code source_ref} 唯一）。 */
@Entity
@Table(schema = "compliance", name = "monitored_txn")
public class MonitoredTxnEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "source_ref", nullable = false, updatable = false)
    private String sourceRef;
    @Column(name = "source_type", nullable = false)
    private String sourceType;
    @Column(name = "subject_code", nullable = false)
    private String subjectCode;
    @Column(name = "trade_date", nullable = false)
    private LocalDate tradeDate;
    private String product;
    private String side;
    private String pair;
    @Column(nullable = false, precision = 20, scale = 2)
    private BigDecimal notional;
    @Column(name = "notional_ccy")
    private String notionalCcy;
    @Column(name = "usd_amount", nullable = false, precision = 20, scale = 2)
    private BigDecimal usdAmount;
    @Column(name = "value_date")
    private LocalDate valueDate;
    @Column(name = "event_id")
    private String eventId;
    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    protected MonitoredTxnEntity() {}

    public MonitoredTxnEntity(String sourceRef, String sourceType, String subjectCode, LocalDate tradeDate,
                              String product, String side, String pair, BigDecimal notional, String notionalCcy,
                              BigDecimal usdAmount, LocalDate valueDate, String eventId, Instant receivedAt) {
        this.sourceRef = sourceRef;
        this.sourceType = sourceType;
        this.subjectCode = subjectCode;
        this.tradeDate = tradeDate;
        this.product = product;
        this.side = side;
        this.pair = pair;
        this.notional = notional;
        this.notionalCcy = notionalCcy;
        this.usdAmount = usdAmount;
        this.valueDate = valueDate;
        this.eventId = eventId;
        this.receivedAt = receivedAt;
    }

    static MonitoredTxnEntity from(MonitoredTxn t) {
        return new MonitoredTxnEntity(t.sourceRef(), t.sourceType(), t.subjectCode(), t.tradeDate(), t.product(),
                t.side(), t.pair(), t.notional(), t.notionalCcy(), t.usdAmount(), t.valueDate(), t.eventId(),
                t.receivedAt());
    }

    MonitoredTxn toDomain() {
        return new MonitoredTxn(id, sourceRef, sourceType, subjectCode, tradeDate, product, side, pair, notional,
                notionalCcy, usdAmount, valueDate, eventId, receivedAt);
    }

    public Long getId() { return id; }
    public String getSourceRef() { return sourceRef; }
    public String getSourceType() { return sourceType; }
    public String getSubjectCode() { return subjectCode; }
    public LocalDate getTradeDate() { return tradeDate; }
    public String getProduct() { return product; }
    public String getSide() { return side; }
    public String getPair() { return pair; }
    public BigDecimal getNotional() { return notional; }
    public String getNotionalCcy() { return notionalCcy; }
    public BigDecimal getUsdAmount() { return usdAmount; }
    public LocalDate getValueDate() { return valueDate; }
    public String getEventId() { return eventId; }
    public Instant getReceivedAt() { return receivedAt; }
}
