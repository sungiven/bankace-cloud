package com.bankace.common.idempotency;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 消费幂等自动配置：存在 {@link JdbcTemplate} 时注册 {@link IdempotentHandler}。
 * 放在 common-core（而非 common-kafka），因为单体形态没有 Kafka 但模块间事件监听同样需要幂等。
 * spring-jdbc 是 common-core 的 optional 依赖：JdbcTemplate 类型只出现在条件嵌套配置里。
 */
@AutoConfiguration(afterName = {
        "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration",
        "org.springframework.boot.autoconfigure.jdbc.JdbcTemplateAutoConfiguration"})
@ConditionalOnClass(name = "org.springframework.jdbc.core.JdbcTemplate")
@EnableConfigurationProperties(IdempotencyProperties.class)
public class IdempotencyAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnBean(JdbcTemplate.class)
    static class JdbcConfiguration {
        @Bean
        @ConditionalOnMissingBean
        IdempotentHandler idempotentHandler(JdbcTemplate jdbc, IdempotencyProperties props) {
            return new IdempotentHandler(jdbc, props.getSchemas());
        }
    }
}
