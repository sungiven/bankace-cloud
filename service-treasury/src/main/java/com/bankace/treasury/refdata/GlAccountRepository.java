package com.bankace.treasury.refdata;

import org.springframework.data.jpa.repository.JpaRepository;

public interface GlAccountRepository extends JpaRepository<GlAccount, GlAccount.Key> {}
