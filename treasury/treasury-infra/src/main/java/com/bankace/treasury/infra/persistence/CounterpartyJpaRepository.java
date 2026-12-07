package com.bankace.treasury.infra.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

interface CounterpartyJpaRepository extends JpaRepository<CounterpartyEntity, String> {}
