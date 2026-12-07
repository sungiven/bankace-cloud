package com.bankace.compliance.application.port;

import java.util.Collection;
import java.util.List;

/** 出站端口：告警 ↔ 流水关联（唯一 (alertId, txnId)）。 */
public interface AlertTxnRepository {
    void attach(long alertId, long txnId);

    /** 告警所挂流水 id，按挂接顺序。 */
    List<Long> txnIdsOf(long alertId);

    /** txnIds 中已挂在同 (rule, subject) 任一告警（不论状态）上的流水 id。 */
    List<Long> findAttachedTxnIds(String ruleCode, String subjectCode, Collection<Long> txnIds);
}
