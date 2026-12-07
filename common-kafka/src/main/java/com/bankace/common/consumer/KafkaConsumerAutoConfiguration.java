package com.bankace.common.consumer;

import com.bankace.common.event.InfraFailures;
import com.bankace.common.event.InvalidEventException;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.RecordInterceptor;
import org.springframework.kafka.support.KafkaUtils;
import org.springframework.kafka.support.serializer.DeserializationException;
import org.springframework.util.backoff.ExponentialBackOff;

/**
 * 事件消费侧自动配置（{@code bankace.consumer.enabled=true} 且存在 spring-kafka 与 {@link KafkaTemplate} 时生效）。
 * <p>
 * 只注册 {@link CommonErrorHandler} 与 {@link RecordInterceptor} 两个 bean，不替换 Boot 的
 * {@code kafkaListenerContainerFactory}：Boot 的 {@code KafkaAnnotationDrivenConfiguration} 会把容器中唯一的
 * CommonErrorHandler / RecordInterceptor 挂到默认工厂上。服务若自定义了 CommonErrorHandler 则本配置让位。
 * <p>
 * spring-kafka 是 common-kafka 的直接依赖；本配置仍按 {@code @ConditionalOnBean(KafkaTemplate)} 等条件生效，
 * 引入 common-kafka 但未配置 Kafka 的应用不受影响。
 * <p>
 * 重试语义：业务 / 数据异常按 {@code bankace.consumer.backoff} 有界重试后进死信 {@code <topic>.<groupId>.DLT}；
 * {@link InvalidEventException} 等不可重试异常直接进死信；基础设施异常（见 {@link InfraFailures}）无限重试、永不进死信。
 * <p>
 * <b>新增消费者须知</b>（详见仓库根 README「新增事件消费者清单」）：开启 {@code bankace.consumer.enabled}；
 * 用 {@link com.bankace.common.event.EnvelopeReader} 注册载荷类型；在 {@code @Transactional} 内调用 {@code IdempotentHandler.handleOnce}（并在 {@code bankace.idempotency.schemas} 配置该消费者的 schema）；
 * 在 kafka-init 预建 DLT 主题（broker 关闭自动建 topic）；只用 String 反序列化（或自备 ByteArray 模板）；
 * 自定义容器工厂或存在多个 RecordInterceptor 时本配置的 bean 不会被自动挂上（静默绕过）。
 */
@AutoConfiguration(afterName = "org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration")
@ConditionalOnProperty(prefix = "bankace.consumer", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(ConsumerProperties.class)
public class KafkaConsumerAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.kafka.core.KafkaTemplate")
    @ConditionalOnBean(KafkaTemplate.class)
    static class ListenerSupportConfiguration {

        private static final Logger log = LoggerFactory.getLogger(KafkaConsumerAutoConfiguration.class);

        @Bean
        @ConditionalOnMissingBean(CommonErrorHandler.class)
        DefaultErrorHandler bankaceConsumerErrorHandler(KafkaTemplate<?, ?> kafka, ConsumerProperties props) {
            // 死信主题 <原主题>.<groupId>.DLT；分区 -1 交给生产者按 key 选分区，DLT 分区数可少于源主题
            DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafka, (record, ex) -> {
                String group = KafkaUtils.getConsumerGroupId();
                if (group == null) {
                    group = "unknown-group";
                }
                String dlt = record.topic() + "." + group + ".DLT";
                log.error("event sent to DLT {} (topic={}, partition={}, offset={}): {}",
                        dlt, record.topic(), record.partition(), record.offset(), ex.getMessage());
                return new TopicPartition(dlt, -1);
            });
            ConsumerProperties.Backoff b = props.getBackoff();
            ExponentialBackOff backOff = new ExponentialBackOff(b.getInitial().toMillis(), b.getMultiplier());
            backOff.setMaxInterval(b.getMaxInterval().toMillis());
            backOff.setMaxElapsedTime(b.getMaxElapsed().toMillis());
            DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, backOff);
            handler.addNotRetryableExceptions(InvalidEventException.class, DeserializationException.class,
                    JsonProcessingException.class);
            // 裁决 Y：基础设施 / 瞬时故障无限退避、永不进死信（积压即告警）；业务 / 数据异常仍走上面的有界重试 → 死信
            long infraMax = props.getInfraBackoff().getMaxInterval().toMillis();
            handler.setBackOffFunction(
                    InfraBackOff.backOffFunction(b.getInitial().toMillis(), b.getMultiplier(), infraMax));
            handler.setRetryListeners((record, ex, deliveryAttempt) -> {
                if (InfraFailures.isInfra(ex)) {
                    log.warn("infra failure, will retry without DLT (topic={}, partition={}, offset={}, attempt={}): {}",
                            record.topic(), record.partition(), record.offset(), deliveryAttempt, NestedExceptionUtils.getMostSpecificCause(ex).toString());
                }
            });
            return handler;
        }

        @Bean
        @ConditionalOnMissingBean(RecordInterceptor.class)
        TraceIdRecordInterceptor traceIdRecordInterceptor() {
            return new TraceIdRecordInterceptor();
        }
    }
}
