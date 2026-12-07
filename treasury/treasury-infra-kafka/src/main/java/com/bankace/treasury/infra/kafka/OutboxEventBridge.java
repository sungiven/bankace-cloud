package com.bankace.treasury.infra.kafka;

import com.bankace.common.event.EventEnvelope;
import com.bankace.common.outbox.OutboxPublisher;
import com.bankace.contracts.treasury.DealBookedEnvelope;
import com.bankace.contracts.treasury.DealRejectedEnvelope;
import com.bankace.contracts.treasury.DealSubmittedEnvelope;
import com.bankace.contracts.treasury.TreasuryEventEnvelope;
import com.bankace.contracts.treasury.TreasuryTopics;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 微服务形态的事件外发：成交事务<b>提交前、同一事务内</b>把对外信封写入 outbox_event
 * （主题 {@link TreasuryTopics#DEAL}、key = dealNo），之后由 common-kafka 的 {@code OutboxRelay} 发出。
 * 写 outbox 失败会让成交事务回滚，与改造前"业务代码直接写 outbox"的原子性一致；事务回滚时本监听器不触发。
 * 同一成交的事件仍由成交行锁串行化（锁持有到提交），outbox 的 seq 顺序即按成交号的发布顺序。
 * <p>单体不依赖本模块，故单体中没有本监听器，也不写 outbox_event。
 */
@Component
public class OutboxEventBridge {
    private final OutboxPublisher outbox;

    public OutboxEventBridge(OutboxPublisher outbox) {
        this.outbox = outbox;
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void on(DealSubmittedEnvelope e) {
        write(e);
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void on(DealRejectedEnvelope e) {
        write(e);
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void on(DealBookedEnvelope e) {
        write(e);
    }

    private void write(TreasuryEventEnvelope e) {
        outbox.publish(TreasuryTopics.DEAL, e.aggregateId(), toEventEnvelope(e));
    }

    /** 具体信封 → 线上信封（字段一一对应，JSON 与改造前完全一致）。 */
    static EventEnvelope<Object> toEventEnvelope(TreasuryEventEnvelope e) {
        return new EventEnvelope<>(e.eventId(), e.eventType(), e.eventVersion(), e.aggregateType(), e.aggregateId(),
                e.occurredAt(), e.producer(), e.traceId(), e.payload());
    }
}
