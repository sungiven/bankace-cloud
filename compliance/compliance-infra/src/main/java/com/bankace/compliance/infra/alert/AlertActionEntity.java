package com.bankace.compliance.infra.alert;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** 处置审计轨迹。action 取 CREATE / ATTACH_TXN / ACCEPT / NOTE / CLOSE / ESCALATE。 */
@Entity
@Table(schema = "compliance", name = "alert_action")
public class AlertActionEntity {
    public static final String CREATE = "CREATE";
    public static final String ATTACH_TXN = "ATTACH_TXN";
    public static final String ACCEPT = "ACCEPT";
    public static final String NOTE = "NOTE";
    public static final String CLOSE = "CLOSE";
    public static final String ESCALATE = "ESCALATE";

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

    public AlertActionEntity(Long alertId, String action, String actorId, String actorName, String role,
                             String comment, Instant at) {
        this.alertId = alertId;
        this.action = action;
        this.actorId = actorId;
        this.actorName = actorName;
        this.role = role;
        this.comment = comment;
        this.at = at;
    }

    public Long getId() { return id; }
    public Long getAlertId() { return alertId; }
    public String getAction() { return action; }
    public String getActorId() { return actorId; }
    public String getActorName() { return actorName; }
    public String getRole() { return role; }
    public String getComment() { return comment; }
    public Instant getAt() { return at; }
}
