package com.bankace.compliance.domain.alert;

import java.time.Instant;

/** 告警处置审计轨迹的一行（只增不改）。id 在落库前为 null。 */
public record AlertAction(Long id, Long alertId, AlertActionType action, String actorId, String actorName,
                          String role, String comment, Instant at) {
    /** 系统动作的操作人 id / 展示名。 */
    public static final String SYSTEM_ACTOR = "system";
    /** 系统动作的角色。 */
    public static final String SYSTEM_ROLE = "SYSTEM";
    /** 操作人无角色时审计记录的角色。 */
    public static final String UNKNOWN_ROLE = "UNKNOWN";

    /** 系统（规则引擎）产生的审计记录。 */
    public static AlertAction system(Long alertId, AlertActionType action, String comment, Instant at) {
        return new AlertAction(null, alertId, action, SYSTEM_ACTOR, SYSTEM_ACTOR, SYSTEM_ROLE, comment, at);
    }

    static AlertAction by(AlertActor actor, Long alertId, AlertActionType action, String comment, Instant at) {
        String role = actor.role() == null ? UNKNOWN_ROLE : actor.role();
        return new AlertAction(null, alertId, action, actor.id(), actor.displayName(), role, comment, at);
    }
}
