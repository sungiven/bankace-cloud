package com.bankace.treasury.infra.event;

import com.bankace.common.event.EventEnvelope;
import com.bankace.common.outbox.OutboxPublisher;
import com.bankace.contracts.treasury.DealBooked;
import com.bankace.contracts.treasury.DealEventTypes;
import com.bankace.contracts.treasury.DealRejected;
import com.bankace.contracts.treasury.DealSide;
import com.bankace.contracts.treasury.DealSubmitted;
import com.bankace.contracts.treasury.TreasuryTopics;
import com.bankace.treasury.application.port.DealEventPort;
import com.bankace.treasury.domain.deal.Deal;
import com.bankace.treasury.domain.pricing.Side;
import org.springframework.stereotype.Component;

/**
 * {@link DealEventPort} 的 Outbox 实现（暂时；由原 {@code DealEventPublisher} 改造）：成交领域事件 → outbox_event，
 * 主题 {@link TreasuryTopics#DEAL}、key = dealNo、producer {@code service-treasury}。须在调用方事务内
 * （{@link OutboxPublisher#publish} 为 MANDATORY）；同一成交的写入由行锁串行化以保证 key 内顺序。
 */
@Component
public class OutboxDealEventPublisher implements DealEventPort {
    public static final String TOPIC = TreasuryTopics.DEAL;
    private static final String PRODUCER = "service-treasury";

    private final OutboxPublisher outbox;

    public OutboxDealEventPublisher(OutboxPublisher outbox) {
        this.outbox = outbox;
    }

    @Override
    public void submitted(Deal d) {
        send(DealEventTypes.SUBMITTED, d, new DealSubmitted(d.dealNo(), d.pair(), side(d.side()),
                d.notional(), d.clientRate(), d.counterpartyCode(), d.makerId()));
    }

    @Override
    public void rejected(Deal d) {
        send(DealEventTypes.REJECTED, d, new DealRejected(d.dealNo(), d.pair(), side(d.side()),
                d.notional(), d.clientRate(), d.counterpartyCode(), d.makerId(), d.checkerId(),
                d.rejectReason()));
    }

    @Override
    public void booked(Deal d, int journalLines, String mt300Ref) {
        send(DealEventTypes.BOOKED, d, new DealBooked(d.dealNo(), d.product(), side(d.side()), d.pair(),
                d.notional(), d.clientRate(), d.counterAmount(), d.spreadIncome(), d.usdEquivalent(),
                d.counterpartyCode(), d.tradeDate(), d.valueDate(), d.book(), d.contractNo(),
                d.makerId(), d.checkerId(), d.approvedAt(), journalLines, mt300Ref));
    }

    private static DealSide side(Side s) {
        return DealSide.valueOf(s.name());
    }

    private void send(String type, Deal d, Object payload) {
        outbox.publish(TOPIC, d.dealNo(), EventEnvelope.of(type, "Deal", d.dealNo(), PRODUCER, payload));
    }
}
