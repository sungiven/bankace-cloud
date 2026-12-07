package com.bankace.compliance.infra.api;

import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.common.security.RequirePermission;
import com.bankace.compliance.infra.monitoring.MonitoredTxnEntity;
import com.bankace.compliance.infra.monitoring.MonitoredTxnRepository;
import com.bankace.compliance.infra.monitoring.RuleHitEntity;
import com.bankace.compliance.infra.monitoring.RuleHitRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Transactional(readOnly = true)
public class MonitoringQueryController {
    private final MonitoredTxnRepository txns;
    private final RuleHitRepository hits;

    public MonitoringQueryController(MonitoredTxnRepository txns, RuleHitRepository hits) {
        this.txns = txns;
        this.hits = hits;
    }

    public record MonitoredTxnView(String sourceRef, String subjectCode, LocalDate tradeDate, String pair,
                                   String side, BigDecimal notional, BigDecimal usdAmount, Instant receivedAt,
                                   List<String> hits) {}

    @GetMapping("/monitored-transactions")
    @RequirePermission(module = Module.COMPLIANCE, level = PermissionLevel.VIEW)
    public List<MonitoredTxnView> list(@RequestParam(required = false) String subject,
            @RequestParam(required = false) String sourceRef, @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        Pageable p = PagingSupport.page(page, size, Sort.by(Sort.Order.desc("receivedAt"), Sort.Order.desc("id")));
        List<MonitoredTxnEntity> rows = txns.search(subject, sourceRef, p);
        // 命中一次批量取，避免 N+1
        Map<Long, List<String>> hitsByTxn = new HashMap<>();
        if (!rows.isEmpty()) {
            for (RuleHitEntity h : hits.findByTxnIdIn(rows.stream().map(MonitoredTxnEntity::getId).toList())) {
                hitsByTxn.computeIfAbsent(h.getTxnId(), k -> new ArrayList<>()).add(h.getRuleCode());
            }
        }
        return rows.stream().map(t -> new MonitoredTxnView(t.getSourceRef(), t.getSubjectCode(), t.getTradeDate(),
                t.getPair(), t.getSide(), t.getNotional(), t.getUsdAmount(), t.getReceivedAt(),
                hitsByTxn.getOrDefault(t.getId(), List.of()).stream().sorted().toList())).toList();
    }
}
