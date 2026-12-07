package com.bankace.core.event;

import com.bankace.core.model.Money;

/**
 * 成交已入账事件（跨服务契约）。
 * dealNo 用字符串而非领域 VO，保持契约可序列化、不反向依赖某服务的领域层。
 *
 * 配合 Spring Modulith 时可加 @Externalized，使其单体走进程内、拆服务时自动外发 Kafka：
 *   @Externalized("deal-booked::#{#this.dealNo}")
 */
public record DealBooked(String dealNo, Money amount) implements DomainEvent {
}
