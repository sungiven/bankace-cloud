package com.bankace.treasury.domain.deal;

import java.time.Instant;

/** 成交审计轨迹一行（SUBMIT / REJECT / APPROVE）。 */
public record DealAudit(String dealNo, Instant at, String userId, String userName, String role, String action,
        String comment) {
    public static final String SUBMIT = "SUBMIT";
    public static final String REJECT = "REJECT";
    public static final String APPROVE = "APPROVE";

    /** 以当前时刻记一条审计。 */
    public static DealAudit of(String dealNo, DealActor actor, String action, String comment) {
        return new DealAudit(dealNo, Instant.now(), actor.userId(), actor.name(), actor.role(), action, comment);
    }
}
