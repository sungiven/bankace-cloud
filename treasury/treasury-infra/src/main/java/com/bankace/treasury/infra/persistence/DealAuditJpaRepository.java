package com.bankace.treasury.infra.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface DealAuditJpaRepository extends JpaRepository<DealAuditEntity, Long> {
    List<DealAuditEntity> findByDealNoOrderByIdAsc(String dealNo);
}
