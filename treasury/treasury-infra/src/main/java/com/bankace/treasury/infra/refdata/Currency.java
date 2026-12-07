package com.bankace.treasury.infra.refdata;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;

@Entity
@Table(schema = "treasury", name = "currency")
public class Currency {
    @Id
    private String code;
    private int decimals;
    private BigDecimal usdPer;

    protected Currency() {}

    public String getCode() { return code; }
    public int getDecimals() { return decimals; }
    public BigDecimal getUsdPer() { return usdPer; }
}
