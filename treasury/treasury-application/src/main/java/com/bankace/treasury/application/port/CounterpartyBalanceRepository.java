package com.bankace.treasury.application.port;

import com.bankace.treasury.domain.refdata.CounterpartyBalance;
import java.util.Optional;

/** 出站端口：对手结算余额（行级悲观锁）。 */
public interface CounterpartyBalanceRepository {
    /** 不加锁读取。 */
    Optional<CounterpartyBalance> find(String counterpartyCode, String currency);

    /** 加 PESSIMISTIC_WRITE 行锁读取。 */
    Optional<CounterpartyBalance> findForUpdate(String counterpartyCode, String currency);

    /** 缺行时并发安全地插入 0 余额行（已存在则不动）。 */
    void ensureExists(String counterpartyCode, String currency);

    /** 写回已存在行的余额（须在调用方事务内、且该行已加锁）。 */
    void save(CounterpartyBalance balance);
}
