package com.bankace.compliance.infra.persistence;

import com.bankace.compliance.domain.alert.AlertStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AlertJpaRepository extends JpaRepository<AlertEntity, Long> {

    Optional<AlertEntity> findByAlertNo(String alertNo);

    /** 同 (rule, subject) 且处于给定状态的告警，加行锁（FOR UPDATE），按 id 升序。 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from AlertEntity a where a.ruleCode = :rule and a.subjectCode = :subject "
            + "and a.status in :statuses order by a.id")
    List<AlertEntity> findForUpdate(@Param("rule") String ruleCode, @Param("subject") String subjectCode,
                                    @Param("statuses") Collection<AlertStatus> statuses);

    @Query(value = "select nextval('compliance.alert_no_seq')", nativeQuery = true)
    long nextAlertSeq();

    /** 按告警编号加行锁（FOR UPDATE）——状态变更的入口。 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from AlertEntity a where a.alertNo = :alertNo")
    Optional<AlertEntity> findByAlertNoForUpdate(@Param("alertNo") String alertNo);

    /** 队列查询；各过滤条件可空；sourceRef = 挂有该监控流水的告警。排序由 Pageable 给出。 */
    @Query("select a from AlertEntity a where (:status is null or a.status = :status) "
            + "and (:rule is null or a.ruleCode = :rule) and (:subject is null or a.subjectCode = :subject) "
            + "and (:sourceRef is null or exists (select 1 from AlertTxnEntity x, MonitoredTxnEntity t "
            + "where x.alertId = a.id and t.id = x.txnId and t.sourceRef = :sourceRef))")
    List<AlertEntity> search(@Param("status") AlertStatus status, @Param("rule") String rule,
                             @Param("subject") String subject, @Param("sourceRef") String sourceRef,
                             Pageable pageable);
}
