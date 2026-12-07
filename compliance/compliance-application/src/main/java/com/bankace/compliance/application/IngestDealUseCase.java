package com.bankace.compliance.application;

import com.bankace.common.event.EventEnvelope;
import com.bankace.contracts.treasury.DealBooked;

/** 用例：成交事件入账监控（监控流水 → 规则评估 → 命中记录 / 告警）。 */
public interface IngestDealUseCase {
    /** 消费者名：幂等去重键（processed_event）、Kafka 消费组与死信记录共用。 */
    String CONSUMER = "compliance-monitor";

    /** 幂等入账并评估规则；非法载荷抛 InvalidEventException。须由实现自带 @Transactional。 */
    void ingest(EventEnvelope<DealBooked> envelope);
}
