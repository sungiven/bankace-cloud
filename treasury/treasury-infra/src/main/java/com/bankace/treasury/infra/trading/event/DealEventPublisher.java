package com.bankace.treasury.infra.trading.event;

import com.bankace.common.event.EventEnvelope;
import com.bankace.common.outbox.OutboxPublisher;
import com.bankace.contracts.treasury.DealBooked;
import com.bankace.contracts.treasury.DealEventTypes;
import com.bankace.contracts.treasury.DealRejected;
import com.bankace.contracts.treasury.DealSide;
import com.bankace.contracts.treasury.DealSubmitted;
import com.bankace.contracts.treasury.TreasuryTopics;
import com.bankace.treasury.domain.pricing.Side;
import com.bankace.treasury.infra.trading.DealEntity;
import org.springframework.stereotype.Component;

/** 成交领域事件 → Outbox（须在调用方事务内；同一成交的写入由行锁串行化以保证 key 内顺序）。 */
@Component
public class DealEventPublisher {
    public static final String TOPIC = TreasuryTopics.DEAL;
    private static final String PRODUCER = "service-treasury";

    private final OutboxPublisher outbox;

    public DealEventPublisher(OutboxPublisher outbox) {
        this.outbox = outbox;
    }

    public void submitted(DealEntity d) {
        send(DealEventTypes.SUBMITTED, d, new DealSubmitted(d.getDealNo(), d.getPair(), side(d.getSide()),
                d.getNotional(), d.getClientRate(), d.getCounterpartyCode(), d.getMakerId()));
    }

    public void rejected(DealEntity d) {
        send(DealEventTypes.REJECTED, d, new DealRejected(d.getDealNo(), d.getPair(), side(d.getSide()),
                d.getNotional(), d.getClientRate(), d.getCounterpartyCode(), d.getMakerId(), d.getCheckerId(),
                d.getRejectReason()));
    }

    public void booked(DealEntity d, int journalLines, String mt300Ref) {
        send(DealEventTypes.BOOKED, d, new DealBooked(d.getDealNo(), d.getProduct(), side(d.getSide()), d.getPair(),
                d.getNotional(), d.getClientRate(), d.getCounterAmount(), d.getSpreadIncome(), d.getUsdEquivalent(),
                d.getCounterpartyCode(), d.getTradeDate(), d.getValueDate(), d.getBook(), d.getContractNo(),
                d.getMakerId(), d.getCheckerId(), d.getApprovedAt(), journalLines, mt300Ref));
    }

    private static DealSide side(Side s) {
        return DealSide.valueOf(s.name());
    }

    private void send(String type, DealEntity d, Object payload) {
        outbox.publish(TOPIC, d.getDealNo(), EventEnvelope.of(type, "Deal", d.getDealNo(), PRODUCER, payload));
    }
}
