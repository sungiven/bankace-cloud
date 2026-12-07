package com.bankace.compliance.infra.persistence;

import com.bankace.compliance.domain.rule.RuleChange;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 规则变更历史（只增不改）：一次 PUT 一行，含变更前后的 enabled / params 与操作人。 */
@Entity
@Table(schema = "compliance", name = "monitoring_rule_change")
public class MonitoringRuleChangeEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "rule_code", nullable = false)
    private String ruleCode;
    @Column(name = "old_enabled", nullable = false)
    private boolean oldEnabled;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "old_params", columnDefinition = "jsonb", nullable = false)
    private Map<String, Object> oldParams;
    @Column(name = "new_enabled", nullable = false)
    private boolean newEnabled;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "new_params", columnDefinition = "jsonb", nullable = false)
    private Map<String, Object> newParams;
    @Column(name = "actor_id")
    private String actorId;
    @Column(name = "actor_name")
    private String actorName;
    @Column(nullable = false)
    private Instant at;

    protected MonitoringRuleChangeEntity() {}

    public MonitoringRuleChangeEntity(String ruleCode, boolean oldEnabled, Map<String, Object> oldParams,
                                      boolean newEnabled, Map<String, Object> newParams,
                                      String actorId, String actorName, Instant at) {
        this.ruleCode = ruleCode;
        this.oldEnabled = oldEnabled;
        this.oldParams = oldParams;
        this.newEnabled = newEnabled;
        this.newParams = newParams;
        this.actorId = actorId;
        this.actorName = actorName;
        this.at = at;
    }

    static MonitoringRuleChangeEntity from(RuleChange c) {
        return new MonitoringRuleChangeEntity(c.ruleCode(), c.oldEnabled(), c.oldParams(), c.newEnabled(),
                c.newParams(), c.actorId(), c.actorName(), c.at());
    }

    RuleChange toDomain() {
        return new RuleChange(id, ruleCode, oldEnabled, oldParams, newEnabled, newParams, actorId, actorName, at);
    }

    public Long getId() { return id; }
    public String getRuleCode() { return ruleCode; }
    public boolean isOldEnabled() { return oldEnabled; }
    public Map<String, Object> getOldParams() { return oldParams; }
    public boolean isNewEnabled() { return newEnabled; }
    public Map<String, Object> getNewParams() { return newParams; }
    public String getActorId() { return actorId; }
    public String getActorName() { return actorName; }
    public Instant getAt() { return at; }
}
