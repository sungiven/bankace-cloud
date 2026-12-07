package com.bankace.compliance.application.port;

import com.bankace.compliance.application.PageQuery;
import com.bankace.compliance.domain.alert.Alert;
import com.bankace.compliance.domain.alert.AlertStatus;
import java.util.List;
import java.util.Optional;

/** 出站端口：告警聚合。 */
public interface AlertRepository {
    Optional<Alert> findByAlertNo(String alertNo);

    /** 按编号加行锁（FOR UPDATE）——状态变更的入口。 */
    Optional<Alert> findByAlertNoForUpdate(String alertNo);

    /** 同 (rule, subject) 的活动告警（OPEN / IN_PROGRESS），加行锁，按 id 升序。 */
    List<Alert> findActiveForUpdate(String ruleCode, String subjectCode);

    /** 新告警插入并返回带 id 的告警；已有告警写回可变状态。 */
    Alert save(Alert alert);

    /** 队列查询；过滤条件可空；sourceRef = 挂有该监控流水的告警；按 createdAt、id 降序。 */
    List<Alert> search(AlertStatus status, String ruleCode, String subjectCode, String sourceRef, PageQuery page);
}
