package com.bankace.treasury.infra.limits;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LimitUsageRepository extends JpaRepository<LimitUsageEntity, Long> {
    List<LimitUsageEntity> findByDealNoOrderByIdAsc(String dealNo);
}
