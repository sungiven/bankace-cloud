package com.bankace.treasury.domain.refdata;

/** 交易对手。 */
public record Counterparty(String code, String name, String bic, boolean resident) {}
