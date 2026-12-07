package com.bankace.treasury.infra.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

interface CurrencyJpaRepository extends JpaRepository<CurrencyEntity, String> {}
