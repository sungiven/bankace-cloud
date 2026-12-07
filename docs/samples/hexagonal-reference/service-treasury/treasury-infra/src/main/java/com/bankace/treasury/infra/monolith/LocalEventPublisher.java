package com.bankace.treasury.infra.monolith;

import com.bankace.core.event.DomainEvent;
import com.bankace.treasury.application.port.DomainEventPublisher;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * 单体适配器：领域事件走进程内 ApplicationEventPublisher，其他模块本地监听。
 */
@Component
@ConditionalOnProperty(name = "app.topology", havingValue = "monolith", matchIfMissing = true)
public class LocalEventPublisher implements DomainEventPublisher {

    private final ApplicationEventPublisher delegate;

    public LocalEventPublisher(ApplicationEventPublisher delegate) {
        this.delegate = delegate;
    }

    @Override
    public void publish(DomainEvent event) {
        delegate.publishEvent(event);
    }
}
