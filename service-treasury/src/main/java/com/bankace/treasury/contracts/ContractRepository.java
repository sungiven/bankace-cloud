package com.bankace.treasury.contracts;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ContractRepository extends JpaRepository<PurposeContractEntity, String> {}
