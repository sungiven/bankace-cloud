package com.bankace.compliance.rule;

import com.bankace.compliance.monitoring.TxnFacts;
import java.util.List;
import java.util.Map;

public record RuleResult(RuleCode code, List<TxnFacts> involved, Map<String, Object> details) {}
