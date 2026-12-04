package com.bankace.common.money;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

/** 金额工具：按币种小数位 HALF_UP 舍入。 */
public final class Money {
    public static final int RATE_SCALE = 8;

    private static final Map<String, Integer> DECIMALS =
            Map.of("USD", 2, "EUR", 2, "GBP", 2, "CNY", 2, "KZT", 2);

    private Money() {}

    public static int decimals(String ccy) {
        Integer d = ccy == null ? null : DECIMALS.get(ccy);
        if (d == null) throw new IllegalArgumentException("未知币种: " + ccy);
        return d;
    }

    public static BigDecimal round(BigDecimal amount, String ccy) {
        return amount.setScale(decimals(ccy), RoundingMode.HALF_UP);
    }
}
