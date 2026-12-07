package com.bankace.compliance.infra.rule;

import com.bankace.compliance.infra.monitoring.TxnFacts;
import java.util.List;
import java.util.Map;

public record RuleResult(RuleCode code, List<TxnFacts> involved, Map<String, Object> details) {}
