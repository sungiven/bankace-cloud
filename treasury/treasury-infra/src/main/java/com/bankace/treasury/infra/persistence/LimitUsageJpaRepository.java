package com.bankace.treasury.infra.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface LimitUsageJpaRepository extends JpaRepository<LimitUsageEntity, Long> {
    List<LimitUsageEntity> findByDealNoOrderByIdAsc(String dealNo);
}
