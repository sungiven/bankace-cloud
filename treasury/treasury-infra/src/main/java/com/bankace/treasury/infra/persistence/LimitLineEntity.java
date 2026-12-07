package com.bankace.treasury.infra.persistence;

import com.bankace.treasury.domain.limits.LimitLevel;
import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(schema = "treasury", name = "limit_line")
public class LimitLineEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Enumerated(EnumType.STRING)
    private LimitLevel level;
    private String refKey;
    private String name;
    private BigDecimal limitAmount;
    private BigDecimal usedAmount;
    @Version
    private long version;

    protected LimitLineEntity() {}

    public Long getId() { return id; }
    public LimitLevel getLevel() { return level; }
    public String getRefKey() { return refKey; }
    public String getName() { return name; }
    public BigDecimal getLimitAmount() { return limitAmount; }
    public BigDecimal getUsedAmount() { return usedAmount; }
    public void setUsedAmount(BigDecimal usedAmount) { this.usedAmount = usedAmount; }
    public long getVersion() { return version; }
}
