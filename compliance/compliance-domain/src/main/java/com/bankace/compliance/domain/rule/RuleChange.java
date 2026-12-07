package com.bankace.compliance.domain.rule;

import java.time.Instant;
import java.util.Map;

/** 规则变更记录（只增不改）：一次修改一条，含变更前后的 enabled / params 与操作人。id 在落库前为 null。 */
public record RuleChange(Long id, String ruleCode, boolean oldEnabled, Map<String, Object> oldParams,
                         boolean newEnabled, Map<String, Object> newParams, String actorId, String actorName,
                         Instant at) {}
