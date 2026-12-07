package com.bankace.compliance.domain.alert;

import com.bankace.common.error.BusinessException;
import com.bankace.common.error.CommonErrorCode;
import com.bankace.compliance.domain.ComplianceErrorCode;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * 告警聚合。金额 = 所挂流水 usd 之和；txnCount = 所挂笔数。
 * <p>处置状态机：OPEN → IN_PROGRESS → CLOSED / ESCALATED。每个处置动作先校验状态、再校验操作人，
 * 成功后改状态并返回一条审计记录（由调用方落库）。
 */
public final class Alert {
    private final Long id;
    private final String alertNo;
    private final String ruleCode;
    private final String subjectCode;
    private final String severity;
    private AlertStatus status;
    private BigDecimal totalUsdAmount;
    private int txnCount;
    private String assigneeId;
    private String assigneeName;
    private Disposition disposition;
    private final Instant createdAt;
    private Instant updatedAt;
    private final long version;

    private Alert(Long id, String alertNo, String ruleCode, String subjectCode, String severity, AlertStatus status,
                  BigDecimal totalUsdAmount, int txnCount, String assigneeId, String assigneeName,
                  Disposition disposition, Instant createdAt, Instant updatedAt, long version) {
        this.id = id;
        this.alertNo = alertNo;
        this.ruleCode = ruleCode;
        this.subjectCode = subjectCode;
        this.severity = severity;
        this.status = status;
        this.totalUsdAmount = totalUsdAmount;
        this.txnCount = txnCount;
        this.assigneeId = assigneeId;
        this.assigneeName = assigneeName;
        this.disposition = disposition;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.version = version;
    }

    /** 新告警：OPEN、金额 0、0 笔（尚未落库，id 为 null）。 */
    public static Alert open(String alertNo, String ruleCode, String subjectCode, String severity, Instant now) {
        return new Alert(null, alertNo, ruleCode, subjectCode, severity, AlertStatus.OPEN, BigDecimal.ZERO, 0,
                null, null, null, now, now, 0L);
    }

    /** 由持久化状态重建。 */
    public static Alert restore(Long id, String alertNo, String ruleCode, String subjectCode, String severity,
                                AlertStatus status, BigDecimal totalUsdAmount, int txnCount, String assigneeId,
                                String assigneeName, Disposition disposition, Instant createdAt, Instant updatedAt,
                                long version) {
        return new Alert(id, alertNo, ruleCode, subjectCode, severity, status, totalUsdAmount, txnCount, assigneeId,
                assigneeName, disposition, createdAt, updatedAt, version);
    }

    /** 告警编号：{@code ALT-{年份}-{序号}}。 */
    public static String number(int year, long seq) {
        return "ALT-" + year + "-" + seq;
    }

    /** 计入一笔新挂上的流水。 */
    public void addTxn(BigDecimal usdAmount, Instant now) {
        this.totalUsdAmount = this.totalUsdAmount.add(usdAmount);
        this.txnCount++;
        this.updatedAt = now;
    }

    /** 受理：仅 OPEN；受理人 = 操作人。 */
    public AlertAction accept(AlertActor actor, Instant now) {
        requireStatus("受理", AlertStatus.OPEN);
        this.status = AlertStatus.IN_PROGRESS;
        this.assigneeId = actor.id();
        this.assigneeName = actor.displayName();
        return record(AlertActionType.ACCEPT, actor, null, now);
    }

    /** 备注：OPEN 任何人可写；IN_PROGRESS 仅受理人或管理员。 */
    public AlertAction note(AlertActor actor, String comment, Instant now) {
        requireStatus("备注", AlertStatus.OPEN, AlertStatus.IN_PROGRESS);
        if (status == AlertStatus.IN_PROGRESS) requireAssigneeOrAdmin(actor);
        return record(AlertActionType.NOTE, actor, comment, now);
    }

    /** 关闭：仅 IN_PROGRESS，受理人或管理员，必须给出处置结论。 */
    public AlertAction close(AlertActor actor, Disposition disposition, String comment, Instant now) {
        if (disposition == null) throw new BusinessException(CommonErrorCode.VALIDATION, "关闭告警必须给出处置结论");
        requireStatus("关闭", AlertStatus.IN_PROGRESS);
        requireAssigneeOrAdmin(actor);
        this.status = AlertStatus.CLOSED;
        this.disposition = disposition;
        return record(AlertActionType.CLOSE, actor, "[" + disposition + "] " + comment, now);
    }

    /** 升级：仅 IN_PROGRESS，受理人或管理员。 */
    public AlertAction escalate(AlertActor actor, String comment, Instant now) {
        requireStatus("升级", AlertStatus.IN_PROGRESS);
        requireAssigneeOrAdmin(actor);
        this.status = AlertStatus.ESCALATED;
        return record(AlertActionType.ESCALATE, actor, comment, now);
    }

    private void requireStatus(String op, AlertStatus... allowed) {
        for (AlertStatus s : allowed) {
            if (status == s) return;
        }
        throw new BusinessException(ComplianceErrorCode.ALERT_STATE_CONFLICT,
                "告警 " + alertNo + " 当前状态为 " + status + "，不允许" + op);
    }

    private void requireAssigneeOrAdmin(AlertActor actor) {
        if (actor.id() != null && actor.id().equals(assigneeId)) return;
        if (actor.admin()) return;
        throw new BusinessException(ComplianceErrorCode.NOT_ASSIGNEE,
                "仅受理人 " + assigneeName + " 或合规管理员可处置该告警");
    }

    private AlertAction record(AlertActionType type, AlertActor actor, String comment, Instant now) {
        this.updatedAt = now;
        return AlertAction.by(actor, id, type, comment, now);
    }

    public Long id() { return id; }
    public String alertNo() { return alertNo; }
    public String ruleCode() { return ruleCode; }
    public String subjectCode() { return subjectCode; }
    public String severity() { return severity; }
    public AlertStatus status() { return status; }
    public BigDecimal totalUsdAmount() { return totalUsdAmount; }
    public int txnCount() { return txnCount; }
    public String assigneeId() { return assigneeId; }
    public String assigneeName() { return assigneeName; }
    public Disposition disposition() { return disposition; }
    public Instant createdAt() { return createdAt; }
    public Instant updatedAt() { return updatedAt; }
    public long version() { return version; }
}
