package com.bankace.treasury.application.port;

import com.bankace.core.event.DomainEvent;

/**
 * 事件发布端口。单体注入进程内发布器、微服务注入 Kafka(Outbox) 发布器。
 */
public interface DomainEventPublisher {
    void publish(DomainEvent event);
}
