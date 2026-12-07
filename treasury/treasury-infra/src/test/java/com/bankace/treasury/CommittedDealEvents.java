package com.bankace.treasury;

import com.bankace.contracts.treasury.TreasuryEventEnvelope;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 测试用：记录<b>随事务提交</b>的成交信封（回滚的不记），替代原先对 outbox_event 表的断言——
 * treasury-infra 不含 Kafka / Outbox，事件去向由 treasury-infra-kafka（Outbox）或单体（Modulith）决定。
 */
@Component
public class CommittedDealEvents {
    private final Queue<TreasuryEventEnvelope> committed = new ConcurrentLinkedQueue<>();

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(TreasuryEventEnvelope e) {
        committed.add(e);
    }

    /** 已提交的、aggregateId = dealNo 且类型为 type 的信封。 */
    public <T extends TreasuryEventEnvelope> List<T> of(Class<T> type, String dealNo) {
        return committed.stream().filter(type::isInstance).map(type::cast)
                .filter(e -> dealNo.equals(e.aggregateId())).toList();
    }
}
