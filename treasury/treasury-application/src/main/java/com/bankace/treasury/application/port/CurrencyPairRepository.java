package com.bankace.treasury.application.port;

import com.bankace.treasury.domain.refdata.CurrencyPair;
import java.util.Optional;

/** 出站端口：货币对参考数据。 */
public interface CurrencyPairRepository {
    Optional<CurrencyPair> findByPair(String pair);
}
