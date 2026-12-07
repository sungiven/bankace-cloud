package com.bankace.treasury.domain.refdata;

/** 总账科目（科目代码 + 币种）。 */
public record GlAccount(String code, String currency, String name, String normalSide) {}
