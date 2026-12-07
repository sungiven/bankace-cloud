package com.bankace.compliance.infra.persistence;

import com.bankace.compliance.application.port.AlertTxnRepository;
import java.util.Collection;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
class AlertTxnRepositoryAdapter implements AlertTxnRepository {
    private final AlertTxnJpaRepository jpa;

    AlertTxnRepositoryAdapter(AlertTxnJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public void attach(long alertId, long txnId) {
        jpa.save(new AlertTxnEntity(alertId, txnId));
    }

    @Override
    public List<Long> txnIdsOf(long alertId) {
        return jpa.findByAlertIdOrderByIdAsc(alertId).stream().map(AlertTxnEntity::getTxnId).toList();
    }

    @Override
    public List<Long> findAttachedTxnIds(String ruleCode, String subjectCode, Collection<Long> txnIds) {
        return jpa.findAttachedTxnIds(ruleCode, subjectCode, txnIds);
    }
}
