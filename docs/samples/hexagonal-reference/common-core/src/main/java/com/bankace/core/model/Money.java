package com.bankace.core.model;

import java.math.BigDecimal;

/**
 * 共享值对象：金额 + 币种。纯数据契约，可被所有服务安全引用。
 */
public record Money(BigDecimal amount, String currency) {
    public static Money of(String amount, String currency) {
        return new Money(new BigDecimal(amount), currency);
    }
}
