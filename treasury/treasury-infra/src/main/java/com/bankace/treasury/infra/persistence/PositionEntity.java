package com.bankace.treasury.infra.persistence;

import jakarta.persistence.*;
import java.math.BigDecimal;

/** 我行币种头寸（正 = 多头，负 = 空头）。无种子行，首次使用时 upsert。 */
@Entity
@Table(schema = "treasury", name = "position")
public class PositionEntity {
    @Id
    private String currency;
    private BigDecimal amount;
    @Version
    private long version;

    protected PositionEntity() {}

    public String getCurrency() { return currency; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public long getVersion() { return version; }
}
