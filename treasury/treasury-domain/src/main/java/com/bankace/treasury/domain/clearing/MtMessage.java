package com.bankace.treasury.domain.clearing;

import java.time.Instant;

/** 待发 SWIFT 报文。 */
public record MtMessage(String ref, String dealNo, String msgType, String status, String body, Instant createdAt) {
    public static final String MT300 = "MT300";
    public static final String PENDING_SEND = "PENDING_SEND";

    /** 成交确认 MT300：参考号 {@code MT300-<dealNo>}，状态 PENDING_SEND。 */
    public static MtMessage mt300(String dealNo, String body) {
        return new MtMessage(mt300Ref(dealNo), dealNo, MT300, PENDING_SEND, body, Instant.now());
    }

    public static String mt300Ref(String dealNo) {
        return "MT300-" + dealNo;
    }
}
