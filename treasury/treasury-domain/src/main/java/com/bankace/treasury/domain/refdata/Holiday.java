package com.bankace.treasury.domain.refdata;

import java.time.LocalDate;

/** 节假日；{@code currency = "*"} 表示对全部币种生效。 */
public record Holiday(LocalDate date, String currency, String name) {
    public static final String ALL_CURRENCIES = "*";
}
