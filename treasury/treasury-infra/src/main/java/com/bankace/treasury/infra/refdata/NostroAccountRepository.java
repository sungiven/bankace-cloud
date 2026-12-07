package com.bankace.treasury.infra.refdata;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NostroAccountRepository extends JpaRepository<NostroAccount, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select n from NostroAccount n where n.currency = :ccy")
    Optional<NostroAccount> findForUpdate(@Param("ccy") String currency);
}
