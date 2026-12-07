package com.bankace.treasury.domain.contracts;

import java.math.BigDecimal;

/** 合同—成交关联（批准时回填）。 */
public record ContractDealLink(String contractNo, String dealNo, BigDecimal amountUsd) {}
