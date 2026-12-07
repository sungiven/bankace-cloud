package com.bankace.compliance.infra.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 告警 ↔ 流水关联（唯一 (alert_id, txn_id)）。 */
@Entity
@Table(schema = "compliance", name = "alert_txn")
public class AlertTxnEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "alert_id", nullable = false)
    private Long alertId;
    @Column(name = "txn_id", nullable = false)
    private Long txnId;

    protected AlertTxnEntity() {}

    public AlertTxnEntity(Long alertId, Long txnId) {
        this.alertId = alertId;
        this.txnId = txnId;
    }

    public Long getId() { return id; }
    public Long getAlertId() { return alertId; }
    public Long getTxnId() { return txnId; }
}
