package com.bankace.treasury.domain.limits;

import java.math.BigDecimal;

/** 限额占用流水（本步只有 CONSUME；RELEASE 由后续清算/到期步骤引入）。 */
public record LimitUsage(Long limitId, String dealNo, BigDecimal amount, String usageType) {
    public static final String CONSUME = "CONSUME";
}
