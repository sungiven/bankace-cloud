package com.bankace.treasury.domain.refdata;

import java.math.BigDecimal;

/** 对手某币种的结算余额。 */
public record CounterpartyBalance(String counterpartyCode, String currency, BigDecimal balance) {
    public CounterpartyBalance withBalance(BigDecimal newBalance) {
        return new CounterpartyBalance(counterpartyCode, currency, newBalance);
    }
}
