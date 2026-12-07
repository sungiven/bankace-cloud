package com.bankace.treasury.infra.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

interface CurrencyPairJpaRepository extends JpaRepository<CurrencyPairEntity, String> {}
