package com.bankace.compliance.infra.alert;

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

/** 告警。金额 = 所挂流水 usd_amount 之和；txn_count = 所挂笔数。 */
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

    public AlertEntity(String alertNo, String ruleCode, String subjectCode, String severity, Instant now) {
        this.alertNo = alertNo;
        this.ruleCode = ruleCode;
        this.subjectCode = subjectCode;
        this.severity = severity;
        this.status = AlertStatus.OPEN;
        this.totalUsdAmount = BigDecimal.ZERO;
        this.txnCount = 0;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /** 计入一笔新挂上的流水。 */
    public void addTxn(BigDecimal usdAmount, Instant now) {
        this.totalUsdAmount = this.totalUsdAmount.add(usdAmount);
        this.txnCount++;
        this.updatedAt = now;
    }

    public Long getId() { return id; }
    public String getAlertNo() { return alertNo; }
    public String getRuleCode() { return ruleCode; }
    public String getSubjectCode() { return subjectCode; }
    public String getSeverity() { return severity; }
    public AlertStatus getStatus() { return status; }
    public BigDecimal getTotalUsdAmount() { return totalUsdAmount; }
    public int getTxnCount() { return txnCount; }
    public String getAssigneeId() { return assigneeId; }
    public String getAssigneeName() { return assigneeName; }
    public Disposition getDisposition() { return disposition; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public long getVersion() { return version; }

    public void setStatus(AlertStatus status) { this.status = status; }
    public void setAssignee(String id, String name) { this.assigneeId = id; this.assigneeName = name; }
    public void setDisposition(Disposition disposition) { this.disposition = disposition; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
