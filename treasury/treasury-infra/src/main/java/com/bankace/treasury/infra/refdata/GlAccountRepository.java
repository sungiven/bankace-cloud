package com.bankace.treasury.infra.refdata;

import org.springframework.data.jpa.repository.JpaRepository;

public interface GlAccountRepository extends JpaRepository<GlAccount, GlAccount.Key> {}
