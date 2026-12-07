package com.bankace.compliance.infra.persistence;

import com.bankace.compliance.domain.alert.Alert;
import com.bankace.compliance.domain.alert.AlertStatus;
import com.bankace.compliance.domain.alert.Disposition;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;

/** 告警表映射。金额 = 所挂流水 usd_amount 之和；txn_count = 所挂笔数。 */
@Entity
@Table(schema = "compliance", name = "alert")
public class AlertEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "alert_no", nullable = false, updatable = false)
    private String alertNo;
    @Column(name = "rule_code", nullable = false, updatable = false)
    private String ruleCode;
    @Column(name = "subject_code", nullable = false, updatable = false)
    private String subjectCode;
    @Column(nullable = false)
    private String severity;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AlertStatus status;
    @Column(name = "total_usd_amount", nullable = false, precision = 20, scale = 2)
    private BigDecimal totalUsdAmount;
    @Column(name = "txn_count", nullable = false)
    private int txnCount;
    @Column(name = "assignee_id")
    private String assigneeId;
    @Column(name = "assignee_name")
    private String assigneeName;
    @Enumerated(EnumType.STRING)
    private Disposition disposition;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
    @Version
    private long version;

    protected AlertEntity() {}

    /** 新告警行（不可变列取自领域对象，可变列随后经 {@link #apply} 写入）。 */
    static AlertEntity newFrom(Alert a) {
        AlertEntity e = new AlertEntity();
        e.alertNo = a.alertNo();
        e.ruleCode = a.ruleCode();
        e.subjectCode = a.subjectCode();
        e.severity = a.severity();
        e.createdAt = a.createdAt();
        e.apply(a);
        return e;
    }

    /** 写回领域对象的可变状态。 */
    void apply(Alert a) {
        this.status = a.status();
        this.totalUsdAmount = a.totalUsdAmount();
        this.txnCount = a.txnCount();
        this.assigneeId = a.assigneeId();
        this.assigneeName = a.assigneeName();
        this.disposition = a.disposition();
        this.updatedAt = a.updatedAt();
    }

    Alert toDomain() {
        return Alert.restore(id, alertNo, ruleCode, subjectCode, severity, status, totalUsdAmount, txnCount,
                assigneeId, assigneeName, disposition, createdAt, updatedAt, version);
    }

    public Long getId() { return id; }
    public long getVersion() { return version; }
}
