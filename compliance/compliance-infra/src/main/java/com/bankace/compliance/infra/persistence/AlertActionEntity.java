package com.bankace.compliance.infra.persistence;

import com.bankace.compliance.domain.alert.AlertAction;
import com.bankace.compliance.domain.alert.AlertActionType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** 处置审计轨迹表映射。action 取 {@link AlertActionType} 的名字。 */
@Entity
@Table(schema = "compliance", name = "alert_action")
public class AlertActionEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "alert_id", nullable = false)
    private Long alertId;
    @Column(nullable = false)
    private String action;
    @Column(name = "actor_id")
    private String actorId;
    @Column(name = "actor_name")
    private String actorName;
    private String role;
    private String comment;
    @Column(nullable = false)
    private Instant at;

    protected AlertActionEntity() {}

    static AlertActionEntity from(AlertAction a) {
        AlertActionEntity e = new AlertActionEntity();
        e.alertId = a.alertId();
        e.action = a.action().name();
        e.actorId = a.actorId();
        e.actorName = a.actorName();
        e.role = a.role();
        e.comment = a.comment();
        e.at = a.at();
        return e;
    }

    AlertAction toDomain() {
        return new AlertAction(id, alertId, AlertActionType.valueOf(action), actorId, actorName, role, comment, at);
    }
}
