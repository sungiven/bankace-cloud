package com.bankace.common.consumer;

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
 * spring-kafka 是 common-core 的 optional 依赖：Kafka 类型只出现在条件嵌套配置中（沿用 OutboxAutoConfiguration 写法）。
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
                    InfraFailures.backOffFunction(b.getInitial().toMillis(), b.getMultiplier(), infraMax));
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
