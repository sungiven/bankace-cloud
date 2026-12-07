package com.bankace.treasury.infra.trading;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DealAuditRepository extends JpaRepository<DealAuditEntity, Long> {
    List<DealAuditEntity> findByDealNoOrderByIdAsc(String dealNo);
}
