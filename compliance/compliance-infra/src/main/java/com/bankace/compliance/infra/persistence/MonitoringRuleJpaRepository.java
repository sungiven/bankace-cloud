package com.bankace.compliance.infra.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MonitoringRuleJpaRepository extends JpaRepository<MonitoringRuleEntity, String> {
}
