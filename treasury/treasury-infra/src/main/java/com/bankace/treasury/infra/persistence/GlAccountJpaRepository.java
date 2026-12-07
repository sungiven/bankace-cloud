package com.bankace.treasury.infra.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

interface GlAccountJpaRepository extends JpaRepository<GlAccountEntity, GlAccountEntity.Key> {}
