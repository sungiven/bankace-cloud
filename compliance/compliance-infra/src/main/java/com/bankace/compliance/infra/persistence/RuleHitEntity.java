package com.bankace.compliance.infra.persistence;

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

/** 规则命中记录（含仅记录类）；写入走 {@link RuleHitJpaRepository#insertIgnore}，唯一 (txn_id, rule_code)。 */
@Entity
@Table(schema = "compliance", name = "rule_hit")
public class RuleHitEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "txn_id", nullable = false)
    private Long txnId;
    @Column(name = "rule_code", nullable = false)
    private String ruleCode;
    @Column(name = "hit_at", nullable = false)
    private Instant hitAt;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> details;

    protected RuleHitEntity() {}

    public Long getId() { return id; }
    public Long getTxnId() { return txnId; }
    public String getRuleCode() { return ruleCode; }
    public Instant getHitAt() { return hitAt; }
    public Map<String, Object> getDetails() { return details; }
}
