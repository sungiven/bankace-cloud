package com.bankace.compliance.infra.persistence;

import com.bankace.compliance.application.PageQuery;
import com.bankace.compliance.application.port.AlertNumberGenerator;
import com.bankace.compliance.application.port.AlertRepository;
import com.bankace.compliance.domain.alert.Alert;
import com.bankace.compliance.domain.alert.AlertStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Repository;

/** 告警仓储与告警编号序列（compliance.alert_no_seq）的 JPA 实现。 */
@Repository
class AlertRepositoryAdapter implements AlertRepository, AlertNumberGenerator {
    private static final Sort QUEUE_ORDER = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final AlertJpaRepository jpa;

    AlertRepositoryAdapter(AlertJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<Alert> findByAlertNo(String alertNo) {
        return jpa.findByAlertNo(alertNo).map(AlertEntity::toDomain);
    }

    @Override
    public Optional<Alert> findByAlertNoForUpdate(String alertNo) {
        return jpa.findByAlertNoForUpdate(alertNo).map(AlertEntity::toDomain);
    }

    @Override
    public List<Alert> findActiveForUpdate(String ruleCode, String subjectCode) {
        return jpa.findForUpdate(ruleCode, subjectCode, AlertStatus.ACTIVE).stream().map(AlertEntity::toDomain)
                .toList();
    }

    @Override
    public Alert save(Alert alert) {
        if (alert.id() == null) {
            return jpa.save(AlertEntity.newFrom(alert)).toDomain();
        }
        // 同事务内取回的是持久化上下文中的同一实体；版本不符说明领域对象来自别的事务
        AlertEntity e = jpa.findById(alert.id())
                .orElseThrow(() -> new ObjectOptimisticLockingFailureException(AlertEntity.class, alert.id()));
        if (e.getVersion() != alert.version()) {
            throw new ObjectOptimisticLockingFailureException(AlertEntity.class, alert.id());
        }
        e.apply(alert);
        return jpa.save(e).toDomain();
    }

    @Override
    public List<Alert> search(AlertStatus status, String ruleCode, String subjectCode, String sourceRef,
                              PageQuery page) {
        return jpa.search(status, ruleCode, subjectCode, sourceRef, PageRequest.of(page.page(), page.size(),
                QUEUE_ORDER)).stream().map(AlertEntity::toDomain).toList();
    }

    @Override
    public long nextSequence() {
        return jpa.nextAlertSeq();
    }
}
