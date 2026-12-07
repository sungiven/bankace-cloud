package com.bankace.treasury.domain.refdata;

import java.math.BigDecimal;

/** 货币对：中间价、最小报价单位（pip）与单边点数。 */
public record CurrencyPair(String pair, String baseCcy, String termCcy, BigDecimal mid, BigDecimal pip,
        int oneSidePips) {}
