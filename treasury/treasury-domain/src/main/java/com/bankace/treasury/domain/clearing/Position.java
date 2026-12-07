package com.bankace.treasury.domain.clearing;

import java.math.BigDecimal;

/** 我行币种头寸（正 = 多头，负 = 空头）。 */
public record Position(String currency, BigDecimal amount) {
    public Position plus(BigDecimal delta) {
        return new Position(currency, amount.add(delta));
    }
}
