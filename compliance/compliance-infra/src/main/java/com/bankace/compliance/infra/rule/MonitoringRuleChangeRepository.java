package com.bankace.compliance.infra.rule;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MonitoringRuleChangeRepository extends JpaRepository<MonitoringRuleChangeEntity, Long> {
    /** 某规则的变更历史，最新在前。 */
    List<MonitoringRuleChangeEntity> findByRuleCodeOrderByAtDescIdDesc(String ruleCode);
}
