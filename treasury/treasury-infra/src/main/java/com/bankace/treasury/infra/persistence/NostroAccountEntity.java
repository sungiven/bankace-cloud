package com.bankace.treasury.infra.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;

@Entity
@Table(schema = "treasury", name = "nostro_account")
public class NostroAccountEntity {
    @Id
    private String currency;
    private String correspondent;
    private String accountNo;
    private BigDecimal balance;
    @Version
    private long version;

    protected NostroAccountEntity() {}

    public String getCurrency() { return currency; }
    public String getCorrespondent() { return correspondent; }
    public String getAccountNo() { return accountNo; }
    public BigDecimal getBalance() { return balance; }
    public void setBalance(BigDecimal balance) { this.balance = balance; }
    public long getVersion() { return version; }
}
