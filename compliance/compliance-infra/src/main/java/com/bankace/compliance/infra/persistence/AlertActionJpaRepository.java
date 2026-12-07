package com.bankace.compliance.infra.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AlertActionJpaRepository extends JpaRepository<AlertActionEntity, Long> {

    List<AlertActionEntity> findByAlertIdOrderByAtAscIdAsc(Long alertId);
}
