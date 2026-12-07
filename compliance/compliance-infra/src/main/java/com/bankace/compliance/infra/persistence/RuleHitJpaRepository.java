package com.bankace.compliance.infra.persistence;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RuleHitJpaRepository extends JpaRepository<RuleHitEntity, Long> {

    /** 写命中记录；同 (txn_id, rule_code) 已存在则忽略。 */
    @Modifying
    @Query(value = "INSERT INTO compliance.rule_hit (txn_id, rule_code, details) "
            + "VALUES (:txnId, :ruleCode, CAST(:details AS jsonb)) ON CONFLICT DO NOTHING", nativeQuery = true)
    int insertIgnore(@Param("txnId") long txnId, @Param("ruleCode") String ruleCode,
                     @Param("details") String detailsJson);

    List<RuleHitEntity> findByTxnIdIn(Collection<Long> txnIds);
}
