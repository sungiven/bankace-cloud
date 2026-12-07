package com.bankace.compliance.infra.persistence;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AlertTxnJpaRepository extends JpaRepository<AlertTxnEntity, Long> {

    List<AlertTxnEntity> findByAlertIdOrderByIdAsc(Long alertId);

    /** txnIds 中已挂在同 (rule, subject) 任一告警（不论状态）上的流水 id。 */
    @Query("select distinct x.txnId from AlertTxnEntity x, AlertEntity a where a.id = x.alertId "
            + "and a.ruleCode = :rule and a.subjectCode = :subject and x.txnId in :txnIds")
    List<Long> findAttachedTxnIds(@Param("rule") String ruleCode, @Param("subject") String subjectCode,
                                  @Param("txnIds") Collection<Long> txnIds);
}
