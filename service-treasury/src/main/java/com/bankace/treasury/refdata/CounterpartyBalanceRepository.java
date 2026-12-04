package com.bankace.treasury.refdata;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CounterpartyBalanceRepository extends JpaRepository<CounterpartyBalance, CounterpartyBalance.Key> {}
