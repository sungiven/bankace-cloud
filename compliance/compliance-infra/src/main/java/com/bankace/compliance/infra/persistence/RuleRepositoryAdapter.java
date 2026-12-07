package com.bankace.compliance.infra.persistence;

import com.bankace.compliance.application.port.RuleChangeRepository;
import com.bankace.compliance.application.port.RuleDefinitionRepository;
import com.bankace.compliance.domain.rule.RuleChange;
import com.bankace.compliance.domain.rule.RuleDefinition;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Sort;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Repository;

/** 规则定义（@Version 乐观锁）与规则变更历史的 JPA 实现。 */
@Repository
class RuleRepositoryAdapter implements RuleDefinitionRepository, RuleChangeRepository {
    private final MonitoringRuleJpaRepository rules;
    private final MonitoringRuleChangeJpaRepository changes;

    RuleRepositoryAdapter(MonitoringRuleJpaRepository rules, MonitoringRuleChangeJpaRepository changes) {
        this.rules = rules;
        this.changes = changes;
    }

    @Override
    public List<RuleDefinition> findAll() {
        return rules.findAll(Sort.by("code")).stream().map(MonitoringRuleEntity::toDomain).toList();
    }

    @Override
    public Optional<RuleDefinition> findByCode(String code) {
        return rules.findById(code).map(MonitoringRuleEntity::toDomain);
    }

    @Override
    public boolean existsByCode(String code) {
        return rules.existsById(code);
    }

    @Override
    public RuleDefinition save(RuleDefinition rule) {
        // 同事务内取回的是持久化上下文中的同一实体（版本即读到的版本）；读改写之间的并发修改由 @Version 在 flush 时兜底
        MonitoringRuleEntity e = rules.findById(rule.code())
                .orElseThrow(() -> new ObjectOptimisticLockingFailureException(MonitoringRuleEntity.class, rule.code()));
        if (e.getVersion() != rule.version()) {
            throw new ObjectOptimisticLockingFailureException(MonitoringRuleEntity.class, rule.code());
        }
        e.apply(rule);
        return rules.saveAndFlush(e).toDomain();
    }

    @Override
    public void append(RuleChange change) {
        changes.save(MonitoringRuleChangeEntity.from(change));
    }

    @Override
    public List<RuleChange> findByRuleCode(String ruleCode) {
        return changes.findByRuleCodeOrderByAtDescIdDesc(ruleCode).stream().map(MonitoringRuleChangeEntity::toDomain)
                .toList();
    }
}
