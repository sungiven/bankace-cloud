package com.bankace.treasury.application.port;

/** 出站端口：成交编号序列（全局单调递增）。 */
public interface DealNumberSequence {
    long next();
}
