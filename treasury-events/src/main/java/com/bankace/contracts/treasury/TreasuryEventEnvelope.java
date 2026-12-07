package com.bankace.contracts.treasury;

import java.time.Instant;
import java.util.UUID;

/**
 * Treasury 对外事件信封（进程内发布的对象）。每种对外事件一个具体 record（非泛型）：
 * <ul>
 *   <li>{@code eventId} 在发布时生成，随 Modulith 登记表持久化，重投不变，消费端幂等才成立；</li>
 *   <li>登记表按事件类名反序列化，具体类型才能保留 payload 类型。</li>
 * </ul>
 * 字段名与顺序与 common-core 的 {@code EventEnvelope} 相同，序列化后的 JSON 与 Kafka 线上信封一致。
 * 纯 Java（不依赖 common-core）；与 {@code EventEnvelope} 的互转在适配器中完成。
 */
public sealed interface TreasuryEventEnvelope
        permits DealSubmittedEnvelope, DealRejectedEnvelope, DealBookedEnvelope {

    UUID eventId();

    String eventType();

    int eventVersion();

    String aggregateType();

    String aggregateId();

    Instant occurredAt();

    String producer();

    String traceId();

    Object payload();
}
