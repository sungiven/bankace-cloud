package com.bankace.compliance.application.rule;

import com.bankace.common.error.BusinessException;
import com.bankace.common.security.CurrentUser;
import com.bankace.compliance.application.port.RuleChangeRepository;
import com.bankace.compliance.application.port.RuleDefinitionRepository;
import com.bankace.compliance.domain.ComplianceErrorCode;
import com.bankace.compliance.domain.rule.RuleChange;
import com.bankace.compliance.domain.rule.RuleDefinition;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 用例：规则查询、修改与变更历史。 */
@Service
public class RuleService {
    private final RuleDefinitionRepository rules;
    private final RuleChangeRepository changes;

    public RuleService(RuleDefinitionRepository rules, RuleChangeRepository changes) {
        this.rules = rules;
        this.changes = changes;
    }

    @Transactional(readOnly = true)
    public List<RuleDefinition> list() {
        return rules.findAll();
    }

    /**
     * 修改规则启停与参数。version 可选：给出时须等于当前版本，否则 CMP-4092；不给则以读到的当前版本为准
     * （读改写之间的并发修改仍由乐观锁兜底 → 409）。规则写回与变更历史同事务。
     */
    @Transactional
    public RuleDefinition update(String code, boolean enabled, Map<String, Object> params, Long version,
                                 CurrentUser user) {
        RuleDefinition rule = rules.findByCode(code).orElseThrow(() -> notFound(code));
        RuleChange change = rule.update(enabled, params, version, user.userId(), user.displayName(), Instant.now());
        RuleDefinition saved = rules.save(rule);
        // 同一事务写变更历史：规则更新失败（含乐观锁冲突）则历史一并回滚
        changes.append(change);
        return saved;
    }

    @Transactional(readOnly = true)
    public List<RuleChange> changes(String code) {
        if (!rules.existsByCode(code)) throw notFound(code);
        return changes.findByRuleCode(code);
    }

    private static BusinessException notFound(String code) {
        return new BusinessException(ComplianceErrorCode.RULE_NOT_FOUND, "规则不存在: " + code);
    }
}
