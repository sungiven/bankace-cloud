package com.bankace.compliance.infra.persistence;

import com.bankace.compliance.domain.rule.RuleDefinition;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(schema = "compliance", name = "monitoring_rule")
public class MonitoringRuleEntity {
    @Id
    private String code;
    private String name;
    private String category;
    private String action;
    private String severity;
    private boolean enabled;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    private Map<String, Object> params;

    @Column(name = "updated_by")
    private String updatedBy;
    @Column(name = "updated_at")
    private Instant updatedAt;
    @Version
    private long version;

    protected MonitoringRuleEntity() {}

    RuleDefinition toDomain() {
        return new RuleDefinition(code, name, category, action, severity, enabled, params, updatedBy, updatedAt,
                version);
    }

    /** 写回领域对象的可变状态（启停、参数、最后修改人与时间）。 */
    void apply(RuleDefinition r) {
        this.enabled = r.enabled();
        this.params = r.params();
        this.updatedBy = r.updatedBy();
        this.updatedAt = r.updatedAt();
    }

    public String getCode() { return code; }
    public String getName() { return name; }
    public String getCategory() { return category; }
    public String getAction() { return action; }
    public String getSeverity() { return severity; }
    public boolean isEnabled() { return enabled; }
    public Map<String, Object> getParams() { return params; }
    public String getUpdatedBy() { return updatedBy; }
    public Instant getUpdatedAt() { return updatedAt; }
    public long getVersion() { return version; }

    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public void setParams(Map<String, Object> params) { this.params = params; }
    public void setUpdatedBy(String updatedBy) { this.updatedBy = updatedBy; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
