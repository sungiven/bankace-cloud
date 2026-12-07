package com.bankace.common.outbox;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Outbox 自动配置。相关类型只出现在条件嵌套配置里，缺少对应 jar / bean 时不会触发 NoClassDefFoundError。
 * 启用 outbox（{@code bankace.outbox.enabled}，默认 true）时必须配置 {@code bankace.outbox.schema}。
 * 消费幂等 {@code IdempotentHandler} 由 common-core 的 {@code IdempotencyAutoConfiguration} 注册。
 */
@AutoConfiguration(afterName = {
        "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration",
        "org.springframework.boot.autoconfigure.jdbc.JdbcTemplateAutoConfiguration",
        "org.springframework.boot.autoconfigure.jdbc.DataSourceTransactionManagerAutoConfiguration",
        "org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration"})
@ConditionalOnClass(name = "org.springframework.jdbc.core.JdbcTemplate")
@EnableConfigurationProperties(OutboxProperties.class)
public class OutboxAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnBean(JdbcTemplate.class)
    static class JdbcSupportConfiguration {
        @Bean
        @ConditionalOnMissingBean
        @ConditionalOnProperty(prefix = "bankace.outbox", name = "enabled", matchIfMissing = true)
        OutboxPublisher outboxPublisher(JdbcTemplate jdbc, OutboxProperties props) {
            return new OutboxPublisher(jdbc, props.getSchema());
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.kafka.core.KafkaTemplate")
    @ConditionalOnBean({JdbcTemplate.class, KafkaTemplate.class, PlatformTransactionManager.class})
    @ConditionalOnProperty(prefix = "bankace.outbox", name = "enabled", matchIfMissing = true)
    @EnableScheduling
    static class RelayConfiguration {
        @Bean
        @ConditionalOnMissingBean
        @SuppressWarnings("unchecked")
        OutboxRelay outboxRelay(JdbcTemplate jdbc, PlatformTransactionManager txm,
                                KafkaTemplate<?, ?> kafka, OutboxProperties props) {
            return new OutboxRelay(jdbc, new TransactionTemplate(txm), (KafkaTemplate<String, String>) kafka, props);
        }
    }
}
