package com.bankace.compliance.infra.web;

import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.common.security.RequirePermission;
import com.bankace.compliance.application.PageQuery;
import com.bankace.compliance.application.monitoring.MonitoredTxnQueryService;
import com.bankace.compliance.domain.monitoring.MonitoredTxn;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MonitoringQueryController {
    private final MonitoredTxnQueryService query;

    public MonitoringQueryController(MonitoredTxnQueryService query) {
        this.query = query;
    }

    public record MonitoredTxnView(String sourceRef, String subjectCode, LocalDate tradeDate, String pair,
                                   String side, BigDecimal notional, BigDecimal usdAmount, Instant receivedAt,
                                   List<String> hits) {}

    @GetMapping("/monitored-transactions")
    @RequirePermission(module = Module.COMPLIANCE, level = PermissionLevel.VIEW)
    public List<MonitoredTxnView> list(@RequestParam(required = false) String subject,
            @RequestParam(required = false) String sourceRef, @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return query.list(subject, sourceRef, PageQuery.of(page, size)).stream().map(r -> {
            MonitoredTxn t = r.txn();
            return new MonitoredTxnView(t.sourceRef(), t.subjectCode(), t.tradeDate(), t.pair(), t.side(),
                    t.notional(), t.usdAmount(), t.receivedAt(), r.hits());
        }).toList();
    }
}
