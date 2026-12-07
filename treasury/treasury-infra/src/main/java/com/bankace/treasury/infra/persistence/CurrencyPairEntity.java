package com.bankace.treasury.infra.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;

@Entity
@Table(schema = "treasury", name = "currency_pair")
public class CurrencyPairEntity {
    @Id
    private String pair;
    private String baseCcy;
    private String termCcy;
    private BigDecimal mid;
    private BigDecimal pip;
    private int oneSidePips;

    protected CurrencyPairEntity() {}

    public String getPair() { return pair; }
    public String getBaseCcy() { return baseCcy; }
    public String getTermCcy() { return termCcy; }
    public BigDecimal getMid() { return mid; }
    public BigDecimal getPip() { return pip; }
    public int getOneSidePips() { return oneSidePips; }
}
