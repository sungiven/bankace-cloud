package com.bankace.treasury.infra.refdata;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CurrencyPairRepository extends JpaRepository<CurrencyPair, String> {}
