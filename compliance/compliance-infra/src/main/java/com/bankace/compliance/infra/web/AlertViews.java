package com.bankace.compliance.infra.web;

import com.bankace.compliance.application.alert.AlertDetails;
import com.bankace.compliance.domain.alert.Alert;
import com.bankace.compliance.domain.alert.AlertAction;
import com.bankace.compliance.domain.alert.AlertStatus;
import com.bankace.compliance.domain.alert.Disposition;
import com.bankace.compliance.domain.monitoring.MonitoredTxn;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** 预警相关的响应 DTO。 */
public final class AlertViews {
    private AlertViews() {}

    public record AlertSummary(String alertNo, String ruleCode, String subjectCode, String severity,
                               AlertStatus status, BigDecimal totalUsdAmount, int txnCount, String assigneeName,
                               Instant createdAt, Instant updatedAt) {
        static AlertSummary of(Alert a) {
            return new AlertSummary(a.alertNo(), a.ruleCode(), a.subjectCode(), a.severity(), a.status(),
                    a.totalUsdAmount(), a.txnCount(), a.assigneeName(), a.createdAt(), a.updatedAt());
        }
    }

    public record TxnLine(String sourceRef, LocalDate tradeDate, BigDecimal usdAmount, BigDecimal notional,
                          String pair, String side) {
        static TxnLine of(MonitoredTxn t) {
            return new TxnLine(t.sourceRef(), t.tradeDate(), t.usdAmount(), t.notional(), t.pair(), t.side());
        }
    }

    public record ActionLine(String action, String actorName, String role, String comment, Instant at) {
        static ActionLine of(AlertAction x) {
            return new ActionLine(x.action().name(), x.actorName(), x.role(), x.comment(), x.at());
        }
    }

    public record AlertDetail(String alertNo, String ruleCode, String subjectCode, String severity,
                              AlertStatus status, BigDecimal totalUsdAmount, int txnCount, String assigneeName,
                              Instant createdAt, Instant updatedAt, Disposition disposition, List<TxnLine> txns,
                              List<ActionLine> actions) {
        static AlertDetail of(AlertDetails d) {
            Alert a = d.alert();
            return new AlertDetail(a.alertNo(), a.ruleCode(), a.subjectCode(), a.severity(), a.status(),
                    a.totalUsdAmount(), a.txnCount(), a.assigneeName(), a.createdAt(), a.updatedAt(),
                    a.disposition(), d.txns().stream().map(TxnLine::of).toList(),
                    d.actions().stream().map(ActionLine::of).toList());
        }
    }
}
