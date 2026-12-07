package com.bankace.compliance.infra.event;

import com.bankace.common.event.EventEnvelope;
import com.bankace.common.event.EventJson;
import com.bankace.common.event.InfraFailures;
import com.bankace.common.event.InvalidEventException;
import com.bankace.compliance.application.IngestDealUseCase;
import com.bankace.contracts.treasury.DealBooked;
import com.bankace.contracts.treasury.DealBookedEnvelope;
import com.fasterxml.jackson.core.JsonProcessingException;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 单体形态的进程内入站适配器：Treasury 发布的 {@link DealBookedEnvelope} 在发布方事务提交后异步到达，
 * 转为 {@code EventEnvelope<DealBooked>} 交给与 Kafka 监听器相同的 {@link IngestDealUseCase}（用例自带事务）。
 * 微服务形态下本类也在类路径上，但没有进程内的 Treasury 发布方，不会收到事件。
 * <p>失败语义（与微服务对齐，见设计 §5.4）：
 * <ul>
 *   <li>{@link InvalidEventException}：写 {@code dead_letter_event}，正常返回 → Modulith 把本次发布标记完成；</li>
 *   <li>基础设施故障（{@link InfraFailures#isInfra}）：原样抛出 → 发布保持未完成，由重投任务补投；</li>
 *   <li>其它异常：有限重试（{@code bankace.compliance.in-process.max-attempts}，默认 5；间隔从
 *       {@code initial-backoff}（1s）起翻倍、封顶 {@code max-backoff}（10s），经可注入的 {@link RetrySleeper} 等待），
 *       仍失败按非法事件进死信。</li>
 * </ul>
 * 本方法不加 {@code @Transactional}：每次尝试由用例开自己的事务，死信记录另开 REQUIRES_NEW 事务。
 */
@Component
public class DealBookedModuleListener {
    private static final Logger log = LoggerFactory.getLogger(DealBookedModuleListener.class);

    private final IngestDealUseCase ingest;
    private final DeadLetterRecorder deadLetters;
    private final RetrySleeper sleeper;
    private final int maxAttempts;
    private final Duration initialBackoff;
    private final Duration maxBackoff;

    public DealBookedModuleListener(IngestDealUseCase ingest, DeadLetterRecorder deadLetters, RetrySleeper sleeper,
                                    @Value("${bankace.compliance.in-process.max-attempts:5}") int maxAttempts,
                                    @Value("${bankace.compliance.in-process.initial-backoff:1s}") Duration initialBackoff,
                                    @Value("${bankace.compliance.in-process.max-backoff:10s}") Duration maxBackoff) {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("bankace.compliance.in-process.max-attempts 须 >= 1: " + maxAttempts);
        }
        this.ingest = ingest;
        this.deadLetters = deadLetters;
        this.sleeper = sleeper;
        this.maxAttempts = maxAttempts;
        this.initialBackoff = initialBackoff;
        this.maxBackoff = maxBackoff;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(DealBookedEnvelope e) {
        EventEnvelope<DealBooked> env = new EventEnvelope<>(e.eventId(), e.eventType(), e.eventVersion(),
                e.aggregateType(), e.aggregateId(), e.occurredAt(), e.producer(), e.traceId(), e.payload());
        for (int attempt = 1; ; attempt++) {
            try {
                ingest.ingest(env);
                return;
            } catch (InvalidEventException ex) {
                deadLetters.record(IngestDealUseCase.CONSUMER, json(env), ex);
                return;
            } catch (RuntimeException ex) {
                if (InfraFailures.isInfra(ex)) {
                    log.warn("DealBooked {} 进程内投递遇基础设施故障，保持未完成待重投: {}", e.eventId(), ex.toString());
                    throw ex;
                }
                if (attempt >= maxAttempts) {
                    log.error("DealBooked {} 进程内投递 {} 次仍失败，转入死信", e.eventId(), attempt);
                    deadLetters.record(IngestDealUseCase.CONSUMER, json(env), ex);
                    return;
                }
                Duration delay = backoff(attempt);
                log.warn("DealBooked {} 进程内投递第 {} 次失败，{}ms 后重试: {}", e.eventId(), attempt,
                        delay.toMillis(), ex.toString());
                sleep(delay);
            }
        }
    }

    /** 第 attempt 次失败后的等待：initial × 2^(attempt-1)，封顶 max。 */
    Duration backoff(int attempt) {
        Duration d = initialBackoff;
        for (int i = 1; i < attempt && d.compareTo(maxBackoff) < 0; i++) {
            d = d.multipliedBy(2);
        }
        return d.compareTo(maxBackoff) > 0 ? maxBackoff : d;
    }

    private void sleep(Duration d) {
        try {
            sleeper.sleep(d);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("进程内投递重试等待被中断", ie);
        }
    }

    private static String json(EventEnvelope<DealBooked> env) {
        try {
            return EventJson.mapper().writeValueAsString(env);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("事件序列化失败: " + env.eventId(), ex);
        }
    }
}
