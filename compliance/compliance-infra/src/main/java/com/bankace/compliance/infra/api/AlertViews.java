package com.bankace.compliance.infra.api;

import com.bankace.compliance.infra.alert.AlertActionEntity;
import com.bankace.compliance.infra.alert.AlertEntity;
import com.bankace.compliance.infra.alert.AlertStatus;
import com.bankace.compliance.infra.alert.Disposition;
import com.bankace.compliance.infra.monitoring.MonitoredTxnEntity;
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
        static AlertSummary of(AlertEntity a) {
            return new AlertSummary(a.getAlertNo(), a.getRuleCode(), a.getSubjectCode(), a.getSeverity(),
                    a.getStatus(), a.getTotalUsdAmount(), a.getTxnCount(), a.getAssigneeName(), a.getCreatedAt(),
                    a.getUpdatedAt());
        }
    }

    public record TxnLine(String sourceRef, LocalDate tradeDate, BigDecimal usdAmount, BigDecimal notional,
                          String pair, String side) {
        static TxnLine of(MonitoredTxnEntity t) {
            return new TxnLine(t.getSourceRef(), t.getTradeDate(), t.getUsdAmount(), t.getNotional(), t.getPair(),
                    t.getSide());
        }
    }

    public record ActionLine(String action, String actorName, String role, String comment, Instant at) {
        static ActionLine of(AlertActionEntity x) {
            return new ActionLine(x.getAction(), x.getActorName(), x.getRole(), x.getComment(), x.getAt());
        }
    }

    public record AlertDetail(String alertNo, String ruleCode, String subjectCode, String severity,
                              AlertStatus status, BigDecimal totalUsdAmount, int txnCount, String assigneeName,
                              Instant createdAt, Instant updatedAt, Disposition disposition, List<TxnLine> txns,
                              List<ActionLine> actions) {
        static AlertDetail of(AlertEntity a, List<TxnLine> txns, List<ActionLine> actions) {
            return new AlertDetail(a.getAlertNo(), a.getRuleCode(), a.getSubjectCode(), a.getSeverity(),
                    a.getStatus(), a.getTotalUsdAmount(), a.getTxnCount(), a.getAssigneeName(), a.getCreatedAt(),
                    a.getUpdatedAt(), a.getDisposition(), txns, actions);
        }
    }
}
