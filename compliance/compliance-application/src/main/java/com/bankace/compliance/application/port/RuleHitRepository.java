package com.bankace.compliance.application.port;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/** 出站端口：规则命中记录（唯一 (txnId, ruleCode)）。 */
public interface RuleHitRepository {
    /** 写命中记录；同 (txnId, ruleCode) 已存在则忽略。 */
    void insertIgnore(long txnId, String ruleCode, Map<String, Object> details);

    /** 给定流水上的全部命中。 */
    List<Hit> findByTxnIds(Collection<Long> txnIds);

    record Hit(long txnId, String ruleCode) {}
}
