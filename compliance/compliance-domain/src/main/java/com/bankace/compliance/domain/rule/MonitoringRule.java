package com.bankace.compliance.domain.rule;

import java.util.Map;
import java.util.Optional;

public interface MonitoringRule {
    RuleCode code();

    Optional<RuleResult> evaluate(RuleContext ctx, Map<String, Object> params);
}
