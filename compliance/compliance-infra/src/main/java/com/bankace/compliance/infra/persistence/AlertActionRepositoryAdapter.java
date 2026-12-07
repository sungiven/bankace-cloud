package com.bankace.compliance.infra.persistence;

import com.bankace.compliance.application.port.AlertActionRepository;
import com.bankace.compliance.domain.alert.AlertAction;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
class AlertActionRepositoryAdapter implements AlertActionRepository {
    private final AlertActionJpaRepository jpa;

    AlertActionRepositoryAdapter(AlertActionJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public void append(AlertAction action) {
        jpa.save(AlertActionEntity.from(action));
    }

    @Override
    public List<AlertAction> findByAlertId(long alertId) {
        return jpa.findByAlertIdOrderByAtAscIdAsc(alertId).stream().map(AlertActionEntity::toDomain).toList();
    }
}
