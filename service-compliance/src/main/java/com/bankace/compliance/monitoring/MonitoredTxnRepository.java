package com.bankace.compliance.monitoring;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MonitoredTxnRepository extends JpaRepository<MonitoredTxnEntity, Long> {

    Optional<MonitoredTxnEntity> findBySourceRef(String sourceRef);

    boolean existsBySourceRef(String sourceRef);

    List<MonitoredTxnEntity> findBySubjectCodeAndTradeDateBetweenOrderByTradeDateAscIdAsc(
            String subjectCode, LocalDate from, LocalDate to);
}
