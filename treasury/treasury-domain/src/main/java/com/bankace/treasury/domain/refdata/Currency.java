package com.bankace.treasury.domain.refdata;

import java.math.BigDecimal;

/** 币种：小数位与 USD 折算率（1 单位该币种 = usdPer 美元）。 */
public record Currency(String code, int decimals, BigDecimal usdPer) {}
