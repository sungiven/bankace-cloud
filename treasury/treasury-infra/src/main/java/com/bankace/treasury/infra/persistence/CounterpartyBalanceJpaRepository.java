package com.bankace.treasury.infra.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface CounterpartyBalanceJpaRepository extends JpaRepository<CounterpartyBalanceEntity, CounterpartyBalanceEntity.Key> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from CounterpartyBalanceEntity b where b.counterpartyCode = :cp and b.currency = :ccy")
    Optional<CounterpartyBalanceEntity> findForUpdate(@Param("cp") String counterpartyCode, @Param("ccy") String currency);

    /** 收款币种缺行时并发安全地插入 0 余额行。 */
    @Modifying
    @Query(value = "INSERT INTO treasury.counterparty_balance (counterparty_code, currency, balance, version) "
            + "VALUES (:cp, :ccy, 0, 0) ON CONFLICT (counterparty_code, currency) DO NOTHING", nativeQuery = true)
    int ensureExists(@Param("cp") String counterpartyCode, @Param("ccy") String currency);
}
