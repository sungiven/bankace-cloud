package com.bankace.common.persistence;

import javax.sql.DataSource;
import org.springframework.boot.autoconfigure.AbstractDependsOnBeanFactoryPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.orm.jpa.EntityManagerFactoryDependsOnPostProcessor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 按模块 Flyway 自动配置：存在 {@link DataSource} 且配置了 {@code bankace.flyway.modules} 时注册
 * {@code moduleMigrations}，并让 {@code entityManagerFactory}（以及 JdbcTemplate 类 bean）依赖它，
 * 保证 Hibernate 校验 / 业务访问前所有模块 schema 已迁移。
 * <p>使用方须关闭 Boot 自带 Flyway（{@code spring.flyway.enabled: false}）。flyway-core、spring-jdbc、JPA
 * 均为 common-core 的 optional 依赖，相关类型只在条件满足时加载。
 */
@AutoConfiguration(
        afterName = "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration",
        beforeName = {"org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration",
                "org.springframework.boot.autoconfigure.jdbc.JdbcTemplateAutoConfiguration"})
@ConditionalOnClass(name = "org.flywaydb.core.Flyway")
@ConditionalOnBean(DataSource.class)
@ConditionalOnProperty(prefix = "bankace.flyway", name = "modules[0].name")
@EnableConfigurationProperties(ModuleMigrationProperties.class)
public class ModuleMigrationsAutoConfiguration {

    public static final String BEAN_NAME = "moduleMigrations";

    @Bean(name = BEAN_NAME)
    ModuleMigrations moduleMigrations(DataSource dataSource, ModuleMigrationProperties props) {
        return new ModuleMigrations(dataSource, props);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = {"jakarta.persistence.EntityManagerFactory",
            "org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean"})
    static class JpaDependsOnConfiguration {
        @Bean
        static EntityManagerFactoryDependsOnPostProcessor moduleMigrationsEntityManagerFactoryDependsOn() {
            return new EntityManagerFactoryDependsOnPostProcessor(BEAN_NAME);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.jdbc.core.JdbcOperations")
    static class JdbcDependsOnConfiguration {
        @Bean
        static JdbcOperationsDependsOnModuleMigrations moduleMigrationsJdbcOperationsDependsOn() {
            return new JdbcOperationsDependsOnModuleMigrations();
        }
    }

    /**
     * 让 JdbcTemplate 依赖 {@code moduleMigrations}（NamedParameterJdbcTemplate 包装 JdbcTemplate，间接依赖）。
     * Boot 3.5 不再公开 JdbcOperationsDependsOnPostProcessor，故自建子类。
     */
    static class JdbcOperationsDependsOnModuleMigrations extends AbstractDependsOnBeanFactoryPostProcessor {
        JdbcOperationsDependsOnModuleMigrations() {
            super(org.springframework.jdbc.core.JdbcOperations.class, BEAN_NAME);
        }
    }
}
