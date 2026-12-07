package com.bankace.compliance.infra.api;

import com.bankace.common.error.BusinessException;
import com.bankace.compliance.infra.ComplianceErrorCode;
import com.bankace.compliance.infra.alert.AlertActionRepository;
import com.bankace.compliance.infra.alert.AlertEntity;
import com.bankace.compliance.infra.alert.AlertRepository;
import com.bankace.compliance.infra.alert.AlertStatus;
import com.bankace.compliance.infra.alert.AlertTxnEntity;
import com.bankace.compliance.infra.alert.AlertTxnRepository;
import com.bankace.compliance.infra.api.AlertViews.ActionLine;
import com.bankace.compliance.infra.api.AlertViews.AlertDetail;
import com.bankace.compliance.infra.api.AlertViews.AlertSummary;
import com.bankace.compliance.infra.api.AlertViews.TxnLine;
import com.bankace.compliance.infra.monitoring.MonitoredTxnEntity;
import com.bankace.compliance.infra.monitoring.MonitoredTxnRepository;
import java.util.Comparator;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class AlertQueryService {
    private final AlertRepository alerts;
    private final AlertTxnRepository alertTxns;
    private final AlertActionRepository actions;
    private final MonitoredTxnRepository txns;

    public AlertQueryService(AlertRepository alerts, AlertTxnRepository alertTxns, AlertActionRepository actions,
                             MonitoredTxnRepository txns) {
        this.alerts = alerts;
        this.alertTxns = alertTxns;
        this.actions = actions;
        this.txns = txns;
    }

    public List<AlertSummary> list(AlertStatus status, String rule, String subject, String sourceRef, Pageable p) {
        return alerts.search(status, rule, subject, sourceRef, p).stream().map(AlertSummary::of).toList();
    }

    /** 详情：流水经 alert_txn → 一次 findAllById 批量取，动作轨迹一次取，无 N+1。 */
    public AlertDetail detail(String alertNo) {
        AlertEntity a = alerts.findByAlertNo(alertNo).orElseThrow(() ->
                new BusinessException(ComplianceErrorCode.ALERT_NOT_FOUND, "告警不存在: " + alertNo));
        List<Long> txnIds = alertTxns.findByAlertIdOrderByIdAsc(a.getId()).stream()
                .map(AlertTxnEntity::getTxnId).toList();
        List<TxnLine> lines = txns.findAllById(txnIds).stream()
                .sorted(Comparator.comparing(MonitoredTxnEntity::getTradeDate)
                        .thenComparing(MonitoredTxnEntity::getId))
                .map(TxnLine::of).toList();
        List<ActionLine> acts = actions.findByAlertIdOrderByAtAscIdAsc(a.getId()).stream().map(ActionLine::of)
                .toList();
        return AlertDetail.of(a, lines, acts);
    }
}
