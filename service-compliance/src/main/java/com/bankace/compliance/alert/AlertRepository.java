package com.bankace.compliance.alert;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AlertRepository extends JpaRepository<AlertEntity, Long> {

    Optional<AlertEntity> findByAlertNo(String alertNo);

    /** 同 (rule, subject) 且处于给定状态的告警，加行锁（FOR UPDATE），按 id 升序。 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from AlertEntity a where a.ruleCode = :rule and a.subjectCode = :subject "
            + "and a.status in :statuses order by a.id")
    List<AlertEntity> findForUpdate(@Param("rule") String ruleCode, @Param("subject") String subjectCode,
                                    @Param("statuses") Collection<AlertStatus> statuses);

    @Query(value = "select nextval('alert_no_seq')", nativeQuery = true)
    long nextAlertSeq();
}
