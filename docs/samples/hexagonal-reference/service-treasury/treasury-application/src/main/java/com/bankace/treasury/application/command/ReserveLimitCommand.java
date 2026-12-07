package com.bankace.treasury.application.command;

import com.bankace.core.model.Money;

/** 占用限额命令。 */
public record ReserveLimitCommand(String counterparty, Money usdEquivalent) {
}
