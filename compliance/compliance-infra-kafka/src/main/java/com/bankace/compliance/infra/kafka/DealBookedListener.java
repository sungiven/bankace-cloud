package com.bankace.compliance.infra.kafka;

import com.bankace.common.event.EnvelopeReader;
import com.bankace.common.event.EventEnvelope;
import com.bankace.compliance.application.IngestDealUseCase;
import com.bankace.compliance.application.monitoring.MonitoringService;
import com.bankace.contracts.treasury.DealBooked;
import com.bankace.contracts.treasury.DealEventTypes;
import com.bankace.contracts.treasury.TreasuryTopics;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * 成交主题消费者（薄适配器）：解析信封后交给 {@link IngestDealUseCase}。只处理 DealBooked，其它类型
 * （DealSubmitted / DealRejected …）不碰库直接确认。非法消息由用例抛 {@code InvalidEventException}，
 * 由 common-kafka 错误处理器直接投死信（不重试）。
 */
@Component
public class DealBookedListener {
    private static final Logger log = LoggerFactory.getLogger(DealBookedListener.class);

    private final EnvelopeReader reader = new EnvelopeReader(Map.of(DealEventTypes.BOOKED, DealBooked.class));
    private final IngestDealUseCase ingest;

    public DealBookedListener(IngestDealUseCase ingest) {
        this.ingest = ingest;
    }

    @KafkaListener(topics = TreasuryTopics.DEAL, groupId = MonitoringService.CONSUMER, concurrency = "3")
    @SuppressWarnings("unchecked")
    public void onMessage(String value) {
        Optional<EventEnvelope<?>> env = reader.read(value);
        if (env.isEmpty()) {
            log.debug("skip non-DealBooked event");
            return;
        }
        ingest.ingest((EventEnvelope<DealBooked>) env.get());
    }
}
