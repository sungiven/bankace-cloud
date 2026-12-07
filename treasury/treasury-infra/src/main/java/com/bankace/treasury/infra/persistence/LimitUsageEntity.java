package com.bankace.treasury.infra.persistence;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

/** 限额占用流水（本步只有 CONSUME；RELEASE 由后续清算/到期步骤引入）。 */
@Entity
@Table(schema = "treasury", name = "limit_usage")
public class LimitUsageEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long limitId;
    private String dealNo;
    private BigDecimal amount;
    private String usageType;
    private Instant createdAt = Instant.now();

    protected LimitUsageEntity() {}

    public LimitUsageEntity(Long limitId, String dealNo, BigDecimal amount, String usageType) {
        this.limitId = limitId;
        this.dealNo = dealNo;
        this.amount = amount;
        this.usageType = usageType;
    }

    public Long getId() { return id; }
    public Long getLimitId() { return limitId; }
    public String getDealNo() { return dealNo; }
    public BigDecimal getAmount() { return amount; }
    public String getUsageType() { return usageType; }
    public Instant getCreatedAt() { return createdAt; }
}
