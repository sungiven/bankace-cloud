package com.bankace.treasury.infra.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface NostroAccountJpaRepository extends JpaRepository<NostroAccountEntity, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select n from NostroAccountEntity n where n.currency = :ccy")
    Optional<NostroAccountEntity> findForUpdate(@Param("ccy") String currency);
}
