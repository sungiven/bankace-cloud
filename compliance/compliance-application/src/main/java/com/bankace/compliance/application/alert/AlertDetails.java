package com.bankace.compliance.application.alert;

import com.bankace.compliance.domain.alert.Alert;
import com.bankace.compliance.domain.alert.AlertAction;
import com.bankace.compliance.domain.monitoring.MonitoredTxn;
import java.util.List;

/** 告警详情读模型：告警、所挂流水（按 tradeDate、id 升序）、审计轨迹（按时间升序）。 */
public record AlertDetails(Alert alert, List<MonitoredTxn> txns, List<AlertAction> actions) {}
