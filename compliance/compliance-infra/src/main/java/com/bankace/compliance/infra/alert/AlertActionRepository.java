package com.bankace.compliance.infra.alert;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AlertActionRepository extends JpaRepository<AlertActionEntity, Long> {

    List<AlertActionEntity> findByAlertIdOrderByAtAscIdAsc(Long alertId);
}
