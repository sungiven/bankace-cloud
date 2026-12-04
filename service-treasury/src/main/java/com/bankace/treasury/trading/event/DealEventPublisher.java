package com.bankace.treasury.trading.event;

import com.bankace.common.event.EventEnvelope;
import com.bankace.common.outbox.OutboxPublisher;
import com.bankace.treasury.trading.DealEntity;
import org.springframework.stereotype.Component;

/** 成交领域事件 → Outbox（须在调用方事务内；同一成交的写入由行锁串行化以保证 key 内顺序）。 */
@Component
public class DealEventPublisher {
    public static final String TOPIC = "bankace.treasury.deal.v1";
    private static final String PRODUCER = "service-treasury";

    private final OutboxPublisher outbox;

    public DealEventPublisher(OutboxPublisher outbox) {
        this.outbox = outbox;
    }

    public void submitted(DealEntity d) {
        send("DealSubmitted", d, new DealSubmitted(d.getDealNo(), d.getPair(), d.getSide(), d.getNotional(),
                d.getClientRate(), d.getCounterpartyCode(), d.getMakerId()));
    }

    public void rejected(DealEntity d) {
        send("DealRejected", d, new DealRejected(d.getDealNo(), d.getPair(), d.getSide(), d.getNotional(),
                d.getClientRate(), d.getCounterpartyCode(), d.getMakerId(), d.getCheckerId(), d.getRejectReason()));
    }

    public void booked(DealEntity d, int journalLines, String mt300Ref) {
        send("DealBooked", d, new DealBooked(d.getDealNo(), d.getProduct(), d.getSide(), d.getPair(), d.getNotional(),
                d.getClientRate(), d.getCounterAmount(), d.getSpreadIncome(), d.getUsdEquivalent(),
                d.getCounterpartyCode(), d.getValueDate(), d.getBook(), d.getContractNo(), d.getMakerId(),
                d.getCheckerId(), d.getApprovedAt(), journalLines, mt300Ref));
    }

    private void send(String type, DealEntity d, Object payload) {
        outbox.publish(TOPIC, d.getDealNo(), EventEnvelope.of(type, "Deal", d.getDealNo(), PRODUCER, payload));
    }
}
