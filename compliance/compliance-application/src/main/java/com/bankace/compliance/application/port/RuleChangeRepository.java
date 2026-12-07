package com.bankace.compliance.application.port;

import com.bankace.compliance.domain.rule.RuleChange;
import java.util.List;

/** 出站端口：规则变更历史（只增不改）。 */
public interface RuleChangeRepository {
    void append(RuleChange change);

    /** 某规则的变更历史，最新在前。 */
    List<RuleChange> findByRuleCode(String ruleCode);
}
