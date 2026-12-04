package com.bankace.treasury.limits;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LimitRepository extends JpaRepository<LimitLineEntity, Long> {
    Optional<LimitLineEntity> findByLevelAndRefKey(LimitLevel level, String refKey);
}
