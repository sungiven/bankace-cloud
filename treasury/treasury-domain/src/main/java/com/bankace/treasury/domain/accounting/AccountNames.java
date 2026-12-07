package com.bankace.treasury.domain.accounting;

import java.util.Optional;

/** 会计科目名查找（科目代码 + 币种 → 科目名；未配置为空）。 */
@FunctionalInterface
public interface AccountNames {
    Optional<String> nameOf(String accountCode, String currency);
}
