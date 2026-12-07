package com.bankace.compliance.application.alert;

import com.bankace.common.error.BusinessException;
import com.bankace.compliance.application.PageQuery;
import com.bankace.compliance.application.port.AlertActionRepository;
import com.bankace.compliance.application.port.AlertRepository;
import com.bankace.compliance.application.port.AlertTxnRepository;
import com.bankace.compliance.application.port.MonitoredTxnRepository;
import com.bankace.compliance.domain.ComplianceErrorCode;
import com.bankace.compliance.domain.alert.Alert;
import com.bankace.compliance.domain.alert.AlertStatus;
import com.bankace.compliance.domain.monitoring.MonitoredTxn;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 用例：告警队列与详情查询。 */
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

    public List<Alert> list(AlertStatus status, String rule, String subject, String sourceRef, PageQuery page) {
        return alerts.search(status, rule, subject, sourceRef, page);
    }

    /** 详情：流水经关联表一次批量取，动作轨迹一次取，无 N+1。 */
    public AlertDetails detail(String alertNo) {
        Alert a = alerts.findByAlertNo(alertNo).orElseThrow(() ->
                new BusinessException(ComplianceErrorCode.ALERT_NOT_FOUND, "告警不存在: " + alertNo));
        List<MonitoredTxn> lines = txns.findAllById(alertTxns.txnIdsOf(a.id())).stream()
                .sorted(Comparator.comparing(MonitoredTxn::tradeDate).thenComparing(MonitoredTxn::id))
                .toList();
        return new AlertDetails(a, lines, actions.findByAlertId(a.id()));
    }
}
