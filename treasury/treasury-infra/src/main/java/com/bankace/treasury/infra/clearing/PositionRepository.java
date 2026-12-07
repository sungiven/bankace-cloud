package com.bankace.treasury.infra.clearing;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PositionRepository extends JpaRepository<PositionEntity, String> {
    /** 并发安全的"缺行则插入 0"：冲突时什么也不做（并发插入方提交前会在唯一索引上等待）。 */
    @Modifying
    @Query(value = "INSERT INTO treasury.position (currency, amount, version) VALUES (:ccy, 0, 0) "
            + "ON CONFLICT (currency) DO NOTHING", nativeQuery = true)
    int ensureExists(@Param("ccy") String currency);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PositionEntity p where p.currency = :ccy")
    Optional<PositionEntity> findForUpdate(@Param("ccy") String currency);
}
