package com.bankace.treasury.domain.refdata;

import java.math.BigDecimal;

/** 本行在代理行的 Nostro 账户（每币种一个）。 */
public record NostroAccount(String currency, String correspondent, String accountNo, BigDecimal balance) {
    public NostroAccount withBalance(BigDecimal newBalance) {
        return new NostroAccount(currency, correspondent, accountNo, newBalance);
    }
}
