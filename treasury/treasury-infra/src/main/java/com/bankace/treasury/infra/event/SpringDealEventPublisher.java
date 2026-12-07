package com.bankace.treasury.infra.event;

import com.bankace.contracts.treasury.DealBooked;
import com.bankace.contracts.treasury.DealBookedEnvelope;
import com.bankace.contracts.treasury.DealEventTypes;
import com.bankace.contracts.treasury.DealRejected;
import com.bankace.contracts.treasury.DealRejectedEnvelope;
import com.bankace.contracts.treasury.DealSide;
import com.bankace.contracts.treasury.DealSubmitted;
import com.bankace.contracts.treasury.DealSubmittedEnvelope;
import com.bankace.treasury.application.port.DealEventPort;
import com.bankace.treasury.domain.deal.Deal;
import com.bankace.treasury.domain.pricing.Side;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * {@link DealEventPort} 的实现：在调用方的成交事务内经 {@link ApplicationEventPublisher} 发布具体信封
 * （{@code DealSubmittedEnvelope} / {@code DealRejectedEnvelope} / {@code DealBookedEnvelope}）。两种形态相同，
 * 不知道事件后面走哪条路：
 * <ul>
 *   <li>微服务：treasury-infra-kafka 的 {@code OutboxEventBridge} 在提交前（BEFORE_COMMIT、同一事务）写 outbox_event；</li>
 *   <li>单体：Modulith 登记表与业务写入同事务落库，提交后异步投递给进程内监听者。</li>
 * </ul>
 * 须在事务内调用（与原 Outbox 写入的 MANDATORY 语义一致）：事务外发布的事件不会被任何事务监听器处理，故直接拒绝。
 */
@Component
public class SpringDealEventPublisher implements DealEventPort {
    static final String AGGREGATE_TYPE = "Deal";
    static final String PRODUCER = "service-treasury";
    static final int EVENT_VERSION = 1;

    private final ApplicationEventPublisher publisher;

    public SpringDealEventPublisher(ApplicationEventPublisher publisher) {
        this.publisher = publisher;
    }

    @Override
    public void submitted(Deal d) {
        DealSubmitted p = new DealSubmitted(d.dealNo(), d.pair(), side(d.side()), d.notional(), d.clientRate(),
                d.counterpartyCode(), d.makerId());
        publish(new DealSubmittedEnvelope(UUID.randomUUID(), DealEventTypes.SUBMITTED, EVENT_VERSION, AGGREGATE_TYPE,
                d.dealNo(), Instant.now(), PRODUCER, MDC.get("requestId"), p));
    }

    @Override
    public void rejected(Deal d) {
        DealRejected p = new DealRejected(d.dealNo(), d.pair(), side(d.side()), d.notional(), d.clientRate(),
                d.counterpartyCode(), d.makerId(), d.checkerId(), d.rejectReason());
        publish(new DealRejectedEnvelope(UUID.randomUUID(), DealEventTypes.REJECTED, EVENT_VERSION, AGGREGATE_TYPE,
                d.dealNo(), Instant.now(), PRODUCER, MDC.get("requestId"), p));
    }

    @Override
    public void booked(Deal d, int journalLines, String mt300Ref) {
        DealBooked p = new DealBooked(d.dealNo(), d.product(), side(d.side()), d.pair(), d.notional(),
                d.clientRate(), d.counterAmount(), d.spreadIncome(), d.usdEquivalent(), d.counterpartyCode(),
                d.tradeDate(), d.valueDate(), d.book(), d.contractNo(), d.makerId(), d.checkerId(), d.approvedAt(),
                journalLines, mt300Ref);
        publish(new DealBookedEnvelope(UUID.randomUUID(), DealEventTypes.BOOKED, EVENT_VERSION, AGGREGATE_TYPE,
                d.dealNo(), Instant.now(), PRODUCER, MDC.get("requestId"), p));
    }

    private void publish(Object envelope) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalTransactionStateException("成交事件必须在成交事务内发布: " + envelope.getClass().getSimpleName());
        }
        publisher.publishEvent(envelope);
    }

    private static DealSide side(Side s) {
        return DealSide.valueOf(s.name());
    }
}
