package com.bankace.core.event;

/**
 * 领域事件标记接口。放在 common-core 作为跨服务契约。
 * 业务层只认该接口，不关心事件最终走进程内还是 Kafka。
 */
public interface DomainEvent {
}
