package com.bankace.common.consumer;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.util.backoff.BackOff;
import org.springframework.util.backoff.ExponentialBackOff;

/**
 * 基础设施 / 瞬时故障识别（裁决 Y）：数据库连不上、事务开不起来、Redis 断连等不是消息本身的问题，
 * 不能把消息送进死信——此类异常无限重试（指数退避、单次封顶），积压（consumer lag）即告警信号。
 * <p>
 * 按<b>类名</b>匹配（含父类链），沿 cause 链逐层判断：common-core 对 spring-tx / spring-jdbc / Redis 均为
 * optional 依赖，直接引用类型会让未引入这些依赖的服务在类加载时失败。
 */
public final class InfraFailures {

    static final Set<String> INFRA_CLASS_NAMES = Set.of(
            "org.springframework.transaction.CannotCreateTransactionException",
            "org.springframework.dao.DataAccessResourceFailureException",
            "org.springframework.dao.TransientDataAccessException",
            "org.springframework.jdbc.CannotGetJdbcConnectionException",
            "org.springframework.dao.RecoverableDataAccessException",
            "org.springframework.data.redis.RedisConnectionFailureException",
            "java.net.ConnectException",
            "java.sql.SQLTransientException");

    private InfraFailures() {
    }

    /** 异常本身或其 cause 链上任一异常属于（或继承自）基础设施异常即为 true。 */
    public static boolean isInfra(Throwable ex) {
        Map<Throwable, Boolean> seen = new IdentityHashMap<>();
        for (Throwable t = ex; t != null && seen.put(t, Boolean.TRUE) == null; t = t.getCause()) {
            for (Class<?> c = t.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                if (INFRA_CLASS_NAMES.contains(c.getName())) {
                    return true;
                }
            }
        }
        return false;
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
        return (record, ex) -> isInfra(ex) ? unboundedBackOff(initialMs, multiplier, maxIntervalMs) : null;
    }
}
