package com.bankace.treasury.infra.distributed;

import com.bankace.core.event.DomainEvent;
import com.bankace.treasury.application.port.DomainEventPublisher;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * 微服务适配器：领域事件发往 Kafka。
 * 生产应"先写 Outbox，再由中继投递"以保证与业务事务一致；此处示例直发以示意。
 */
@Component
@ConditionalOnProperty(name = "app.topology", havingValue = "distributed")
public class KafkaEventPublisher implements DomainEventPublisher {

    private static final String TOPIC = "treasury-events";

    private final KafkaTemplate<String, Object> kafka;

    public KafkaEventPublisher(KafkaTemplate<String, Object> kafka) {
        this.kafka = kafka;
    }

    @Override
    public void publish(DomainEvent event) {
        kafka.send(TOPIC, event);
    }
}
