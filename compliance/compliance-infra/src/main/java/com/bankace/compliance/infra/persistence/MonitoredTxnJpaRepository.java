package com.bankace.compliance.infra.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MonitoredTxnJpaRepository extends JpaRepository<MonitoredTxnEntity, Long> {

    Optional<MonitoredTxnEntity> findBySourceRef(String sourceRef);

    boolean existsBySourceRef(String sourceRef);

    @Query("select t from MonitoredTxnEntity t where (:subject is null or t.subjectCode = :subject) "
            + "and (:sourceRef is null or t.sourceRef = :sourceRef)")
    List<MonitoredTxnEntity> search(@Param("subject") String subject, @Param("sourceRef") String sourceRef,
                                    Pageable pageable);

    List<MonitoredTxnEntity> findBySubjectCodeAndTradeDateBetweenOrderByTradeDateAscIdAsc(
            String subjectCode, LocalDate from, LocalDate to);
}
