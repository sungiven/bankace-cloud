package com.bankace.compliance.alert;

import com.bankace.common.error.BusinessException;
import com.bankace.common.security.CurrentUser;
import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.compliance.ComplianceErrorCode;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 告警处置状态机：OPEN → IN_PROGRESS → CLOSED / ESCALATED。所有变更先 FOR UPDATE 锁告警行（并发受理时后者等锁，
 * 醒来看到 IN_PROGRESS 即 409），再校验状态与操作人，最后写状态与 alert_action 轨迹。
 */
@Service
public class AlertWorkflowService {
    static final String UNKNOWN_ROLE = "UNKNOWN";

    private final AlertRepository alerts;
    private final AlertActionRepository actions;

    public AlertWorkflowService(AlertRepository alerts, AlertActionRepository actions) {
        this.alerts = alerts;
        this.actions = actions;
    }

    @Transactional
    public void accept(String alertNo, CurrentUser user) {
        AlertEntity a = lock(alertNo);
        requireStatus(a, "受理", AlertStatus.OPEN);
        a.setStatus(AlertStatus.IN_PROGRESS);
        a.setAssignee(user.userId(), displayName(user));
        record(a, AlertActionEntity.ACCEPT, user, null);
    }

    @Transactional
    public void note(String alertNo, String comment, CurrentUser user) {
        AlertEntity a = lock(alertNo);
        requireStatus(a, "备注", AlertStatus.OPEN, AlertStatus.IN_PROGRESS);
        if (a.getStatus() == AlertStatus.IN_PROGRESS) requireAssigneeOrAdmin(a, user);
        record(a, AlertActionEntity.NOTE, user, comment);
    }

    @Transactional
    public void close(String alertNo, Disposition disposition, String comment, CurrentUser user) {
        AlertEntity a = lock(alertNo);
        requireStatus(a, "关闭", AlertStatus.IN_PROGRESS);
        requireAssigneeOrAdmin(a, user);
        a.setStatus(AlertStatus.CLOSED);
        a.setDisposition(disposition);
        record(a, AlertActionEntity.CLOSE, user, "[" + disposition + "] " + comment);
    }

    @Transactional
    public void escalate(String alertNo, String comment, CurrentUser user) {
        AlertEntity a = lock(alertNo);
        requireStatus(a, "升级", AlertStatus.IN_PROGRESS);
        requireAssigneeOrAdmin(a, user);
        a.setStatus(AlertStatus.ESCALATED);
        record(a, AlertActionEntity.ESCALATE, user, comment);
    }

    private AlertEntity lock(String alertNo) {
        return alerts.findByAlertNoForUpdate(alertNo).orElseThrow(() ->
                new BusinessException(ComplianceErrorCode.ALERT_NOT_FOUND, "告警不存在: " + alertNo));
    }

    private static void requireStatus(AlertEntity a, String op, AlertStatus... allowed) {
        for (AlertStatus s : allowed) {
            if (a.getStatus() == s) return;
        }
        throw new BusinessException(ComplianceErrorCode.ALERT_STATE_CONFLICT,
                "告警 " + a.getAlertNo() + " 当前状态为 " + a.getStatus() + "，不允许" + op);
    }

    private static void requireAssigneeOrAdmin(AlertEntity a, CurrentUser user) {
        if (user.userId() != null && user.userId().equals(a.getAssigneeId())) return;
        if (user.levelOf(Module.COMPLIANCE).atLeast(PermissionLevel.ADMIN)) return;
        throw new BusinessException(ComplianceErrorCode.NOT_ASSIGNEE,
                "仅受理人 " + a.getAssigneeName() + " 或合规管理员可处置该告警");
    }

    private void record(AlertEntity a, String action, CurrentUser user, String comment) {
        Instant now = Instant.now();
        a.setUpdatedAt(now);
        String role = user.primaryRole();
        actions.save(new AlertActionEntity(a.getId(), action, user.userId(), displayName(user),
                role == null ? UNKNOWN_ROLE : role, comment, now));
    }

    private static String displayName(CurrentUser user) {
        return user.username() != null ? user.username() : user.name();
    }
}
