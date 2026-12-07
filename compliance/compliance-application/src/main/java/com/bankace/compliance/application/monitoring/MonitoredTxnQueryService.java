package com.bankace.compliance.application.monitoring;

import com.bankace.compliance.application.PageQuery;
import com.bankace.compliance.application.port.MonitoredTxnRepository;
import com.bankace.compliance.application.port.RuleHitRepository;
import com.bankace.compliance.domain.monitoring.MonitoredTxn;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 用例：监控流水查询（含各笔命中的规则编码）。 */
@Service
@Transactional(readOnly = true)
public class MonitoredTxnQueryService {
    private final MonitoredTxnRepository txns;
    private final RuleHitRepository hits;

    public MonitoredTxnQueryService(MonitoredTxnRepository txns, RuleHitRepository hits) {
        this.txns = txns;
        this.hits = hits;
    }

    /** 一笔流水与其命中的规则编码（升序）。 */
    public record MonitoredTxnWithHits(MonitoredTxn txn, List<String> hits) {}

    public List<MonitoredTxnWithHits> list(String subject, String sourceRef, PageQuery page) {
        List<MonitoredTxn> rows = txns.search(subject, sourceRef, page);
        // 命中一次批量取，避免 N+1
        Map<Long, List<String>> hitsByTxn = new HashMap<>();
        if (!rows.isEmpty()) {
            for (RuleHitRepository.Hit h : hits.findByTxnIds(rows.stream().map(MonitoredTxn::id).toList())) {
                hitsByTxn.computeIfAbsent(h.txnId(), k -> new ArrayList<>()).add(h.ruleCode());
            }
        }
        return rows.stream().map(t -> new MonitoredTxnWithHits(t,
                hitsByTxn.getOrDefault(t.id(), List.of()).stream().sorted().toList())).toList();
    }
}
