package com.bankace.treasury.application.port;

import com.bankace.treasury.domain.refdata.Counterparty;
import java.util.Optional;

/** 出站端口：交易对手参考数据。 */
public interface CounterpartyRepository {
    Optional<Counterparty> findByCode(String code);
}
