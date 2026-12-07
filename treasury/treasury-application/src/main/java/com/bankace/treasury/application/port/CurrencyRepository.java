package com.bankace.treasury.application.port;

import com.bankace.treasury.domain.refdata.Currency;
import java.util.Optional;

/** 出站端口：币种参考数据。 */
public interface CurrencyRepository {
    Optional<Currency> findByCode(String code);
}
