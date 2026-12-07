package com.bankace.iam.infra.auth;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LoginLogRepository extends JpaRepository<LoginLogEntity, Long> {
    Optional<LoginLogEntity> findFirstByOrderByIdDesc();
}
