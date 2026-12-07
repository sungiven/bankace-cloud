package com.bankace.common.persistence;

import javax.sql.DataSource;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.sql.init.dependency.DatabaseInitializationDependencyConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

/**
 * 按模块 Flyway 自动配置：存在 {@link DataSource} 且配置了 {@code bankace.flyway.modules} 时注册
 * {@code moduleMigrations}。初始化顺序由 {@link ModuleMigrationsDatabaseInitializerDetector}（spring.factories）
 * 把它登记为数据库初始化器、经 Boot 的 {@link DatabaseInitializationDependencyConfigurer} 统一保证：
 * {@code entityManagerFactory}、JdbcTemplate 类 bean 及其下游（如 Modulith JDBC 事件登记表）都在迁移之后初始化，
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
@Import(DatabaseInitializationDependencyConfigurer.class)
public class ModuleMigrationsAutoConfiguration {

    public static final String BEAN_NAME = "moduleMigrations";

    @Bean(name = BEAN_NAME)
    ModuleMigrations moduleMigrations(DataSource dataSource, ModuleMigrationProperties props) {
        return new ModuleMigrations(dataSource, props);
    }
}
