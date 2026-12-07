package com.bankace.treasury.application.port;

import com.bankace.treasury.domain.refdata.GlAccount;
import java.util.Optional;

/** 出站端口：总账科目。 */
public interface GlAccountRepository {
    Optional<GlAccount> find(String code, String currency);
}
