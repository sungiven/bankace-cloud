package com.bankace.treasury.infra.limits;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LimitRepository extends JpaRepository<LimitLineEntity, Long> {
    Optional<LimitLineEntity> findByLevelAndRefKey(LimitLevel level, String refKey);

    /** 只取 id（标量查询，不把实体装入持久化上下文），供按 id 升序加锁前排序用。 */
    @Query("select l.id from LimitLineEntity l where l.level = :level and l.refKey = :refKey")
    Optional<Long> findIdByLevelAndRefKey(@Param("level") LimitLevel level, @Param("refKey") String refKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from LimitLineEntity l where l.id = :id")
    Optional<LimitLineEntity> findByIdForUpdate(@Param("id") Long id);
}
