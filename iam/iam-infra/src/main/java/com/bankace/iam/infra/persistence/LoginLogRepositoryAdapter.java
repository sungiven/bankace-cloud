package com.bankace.iam.infra.persistence;

import com.bankace.iam.application.port.LoginLogEntry;
import com.bankace.iam.application.port.LoginLogRepository;
import org.springframework.stereotype.Repository;

@Repository
public class LoginLogRepositoryAdapter implements LoginLogRepository {
    private final LoginLogJpaRepository jpa;

    public LoginLogRepositoryAdapter(LoginLogJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public void record(LoginLogEntry e) {
        jpa.save(new LoginLogJpaEntity(e.username(), e.ip(), e.userAgent(), e.success(), e.failureReason()));
    }
}
