package com.bankace.compliance.application.port;

import com.bankace.compliance.domain.alert.AlertAction;
import java.util.List;

/** 出站端口：告警审计轨迹（只增不改）。 */
public interface AlertActionRepository {
    void append(AlertAction action);

    /** 按 at、id 升序。 */
    List<AlertAction> findByAlertId(long alertId);
}
