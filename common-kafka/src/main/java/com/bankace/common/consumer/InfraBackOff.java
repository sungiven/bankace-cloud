package com.bankace.common.consumer;

import com.bankace.common.event.InfraFailures;
import java.util.function.BiFunction;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.util.backoff.BackOff;
import org.springframework.util.backoff.ExponentialBackOff;

/** 基础设施故障的 Kafka 消费退避策略（识别逻辑见 {@link InfraFailures}）。 */
public final class InfraBackOff {

    private InfraBackOff() {
    }

    /**
     * 无上限的指数退避：不设累计时长 / 次数上限，单次间隔封顶 {@code maxIntervalMs}
     * （须小于 {@code max.poll.interval.ms}，默认 300s；DefaultErrorHandler 每次重试前 seek 回原 offset 再 poll）。
     */
    public static BackOff unboundedBackOff(long initialMs, double multiplier, long maxIntervalMs) {
        ExponentialBackOff backOff = new ExponentialBackOff(Math.min(initialMs, maxIntervalMs), multiplier);
        backOff.setMaxInterval(maxIntervalMs);
        backOff.setMaxElapsedTime(Long.MAX_VALUE);
        backOff.setMaxAttempts(Integer.MAX_VALUE);
        return backOff;
    }

    /** 供 {@code DefaultErrorHandler.setBackOffFunction}：基础设施异常 → 无限退避；其它 → null（沿用默认有界退避）。 */
    public static BiFunction<ConsumerRecord<?, ?>, Exception, BackOff> backOffFunction(
            long initialMs, double multiplier, long maxIntervalMs) {
        return (record, ex) -> InfraFailures.isInfra(ex) ? unboundedBackOff(initialMs, multiplier, maxIntervalMs) : null;
    }
}
