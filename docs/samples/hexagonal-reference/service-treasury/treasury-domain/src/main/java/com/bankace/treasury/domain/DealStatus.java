package com.bankace.treasury.domain;

/** 成交状态机：待处理 → 已确认 / 已冲正。 */
public enum DealStatus {
    PENDING,
    CONFIRMED,
    REVERSED
}
