package com.bankace.treasury.infra.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

interface ContractDealLinkJpaRepository extends JpaRepository<ContractDealLinkEntity, ContractDealLinkEntity.Key> {}
