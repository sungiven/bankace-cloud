package com.bankace.treasury.domain.clearing;

import java.math.BigDecimal;

/** SWIFT 数值格式：无千分位、小数点为逗号、去尾零；整数补尾逗号（1085400 → "1085400,"，200.5 → "200,5"）。 */
public final class SwiftFormat {
    private SwiftFormat() {}

    public static String amount(BigDecimal v) {
        return format(v);
    }

    public static String rate(BigDecimal v) {
        return format(v);
    }

    private static String format(BigDecimal v) {
        if (v.signum() < 0) throw new IllegalArgumentException("SWIFT 数值不能为负: " + v);
        String plain = v.stripTrailingZeros().toPlainString();
        int dot = plain.indexOf('.');
        return dot < 0 ? plain + "," : plain.replace('.', ',');
    }
}
