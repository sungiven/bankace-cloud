package com.bankace.treasury.infra.refdata;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CounterpartyRepository extends JpaRepository<Counterparty, String> {}
