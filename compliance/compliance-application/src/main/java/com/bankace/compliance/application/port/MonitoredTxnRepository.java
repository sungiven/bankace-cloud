package com.bankace.compliance.application.port;

import com.bankace.compliance.application.PageQuery;
import com.bankace.compliance.domain.monitoring.MonitoredTxn;
import com.bankace.compliance.domain.monitoring.TxnFacts;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

/** 出站端口：监控流水。 */
public interface MonitoredTxnRepository {
    boolean existsBySourceRef(String sourceRef);

    /** 写入并立即刷库（同事务后续查询可见），返回带 id 的流水。 */
    MonitoredTxn insert(MonitoredTxn txn);

    /** 主体在 [from, to]（含端点）内的全部流水，按 tradeDate、id 升序。 */
    List<TxnFacts> findFacts(String subjectCode, LocalDate from, LocalDate to);

    List<MonitoredTxn> findAllById(Collection<Long> ids);

    /** 流水查询；过滤条件可空；按 receivedAt、id 降序。 */
    List<MonitoredTxn> search(String subjectCode, String sourceRef, PageQuery page);
}
