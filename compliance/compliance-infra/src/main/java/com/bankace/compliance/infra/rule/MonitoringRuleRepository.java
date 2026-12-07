package com.bankace.compliance.infra.rule;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MonitoringRuleRepository extends JpaRepository<MonitoringRuleEntity, String> {
}
