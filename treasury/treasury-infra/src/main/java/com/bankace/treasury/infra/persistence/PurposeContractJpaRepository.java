package com.bankace.treasury.infra.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface PurposeContractJpaRepository extends JpaRepository<PurposeContractEntity, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from PurposeContractEntity c where c.contractNo = :no")
    Optional<PurposeContractEntity> findForUpdate(@Param("no") String contractNo);
}
