package com.bankace.compliance.application.port;

/** 出站端口：告警编号序号（全局递增）。编号格式见 {@code Alert.number}。 */
public interface AlertNumberGenerator {
    long nextSequence();
}
