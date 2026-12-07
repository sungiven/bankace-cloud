package com.bankace.compliance.domain.rule;

import com.bankace.compliance.domain.monitoring.TxnFacts;
import java.util.List;
import java.util.Map;

public record RuleResult(RuleCode code, List<TxnFacts> involved, Map<String, Object> details) {}
