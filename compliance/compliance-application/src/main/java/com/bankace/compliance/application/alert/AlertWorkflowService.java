package com.bankace.compliance.application.alert;

import com.bankace.common.error.BusinessException;
import com.bankace.common.security.CurrentUser;
import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.compliance.application.port.AlertActionRepository;
import com.bankace.compliance.application.port.AlertRepository;
import com.bankace.compliance.domain.ComplianceErrorCode;
import com.bankace.compliance.domain.alert.Alert;
import com.bankace.compliance.domain.alert.AlertAction;
import com.bankace.compliance.domain.alert.AlertActor;
import com.bankace.compliance.domain.alert.Disposition;
import java.time.Instant;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用例：告警处置（受理 / 备注 / 关闭 / 升级）。先 FOR UPDATE 锁告警行（并发受理时后者等锁，醒来看到 IN_PROGRESS
 * 即 409），再交由 {@link Alert} 校验状态与操作人，最后写回状态与审计轨迹。
 */
@Service
public class AlertWorkflowService {
    private final AlertRepository alerts;
    private final AlertActionRepository actions;

    public AlertWorkflowService(AlertRepository alerts, AlertActionRepository actions) {
        this.alerts = alerts;
        this.actions = actions;
    }

    @Transactional
    public void accept(String alertNo, CurrentUser user) {
        AlertActor actor = actorOf(user);
        apply(alertNo, a -> a.accept(actor, Instant.now()));
    }

    @Transactional
    public void note(String alertNo, String comment, CurrentUser user) {
        AlertActor actor = actorOf(user);
        apply(alertNo, a -> a.note(actor, comment, Instant.now()));
    }

    @Transactional
    public void close(String alertNo, Disposition disposition, String comment, CurrentUser user) {
        AlertActor actor = actorOf(user);
        apply(alertNo, a -> a.close(actor, disposition, comment, Instant.now()));
    }

    @Transactional
    public void escalate(String alertNo, String comment, CurrentUser user) {
        AlertActor actor = actorOf(user);
        apply(alertNo, a -> a.escalate(actor, comment, Instant.now()));
    }

    private void apply(String alertNo, Function<Alert, AlertAction> action) {
        Alert alert = alerts.findByAlertNoForUpdate(alertNo).orElseThrow(() ->
                new BusinessException(ComplianceErrorCode.ALERT_NOT_FOUND, "告警不存在: " + alertNo));
        AlertAction audit = action.apply(alert);
        alerts.save(alert);
        actions.append(audit);
    }

    /** 登录用户 → 领域操作人：展示名、主角色、是否合规管理员（COMPLIANCE ≥ ADMIN）。 */
    static AlertActor actorOf(CurrentUser user) {
        return new AlertActor(user.userId(), user.displayName(), user.primaryRole(),
                user.levelOf(Module.COMPLIANCE).atLeast(PermissionLevel.ADMIN));
    }
}
