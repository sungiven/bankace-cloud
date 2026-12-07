package com.bankace.iam.infra.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

public interface LoginLogJpaRepository extends JpaRepository<LoginLogJpaEntity, Long> {}
