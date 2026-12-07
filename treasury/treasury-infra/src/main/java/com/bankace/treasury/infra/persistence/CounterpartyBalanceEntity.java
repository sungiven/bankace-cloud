package com.bankace.treasury.infra.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Objects;

@Entity
@Table(schema = "treasury", name = "counterparty_balance")
@IdClass(CounterpartyBalanceEntity.Key.class)
public class CounterpartyBalanceEntity {
    @Id
    private String counterpartyCode;
    @Id
    private String currency;
    private BigDecimal balance;
    @Version
    private long version;

    protected CounterpartyBalanceEntity() {}

    public String getCounterpartyCode() { return counterpartyCode; }
    public String getCurrency() { return currency; }
    public BigDecimal getBalance() { return balance; }
    public void setBalance(BigDecimal balance) { this.balance = balance; }
    public long getVersion() { return version; }

    public static class Key implements Serializable {
        private String counterpartyCode;
        private String currency;

        public Key() {}
        public Key(String counterpartyCode, String currency) {
            this.counterpartyCode = counterpartyCode;
            this.currency = currency;
        }

        @Override public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(counterpartyCode, k.counterpartyCode) && Objects.equals(currency, k.currency);
        }
        @Override public int hashCode() { return Objects.hash(counterpartyCode, currency); }
    }
}
