package com.bankace.common.persistence;

import java.util.Set;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.sql.init.dependency.DatabaseInitializerDetector;
import org.springframework.util.ClassUtils;

/**
 * 把 {@code moduleMigrations}（{@link ModuleMigrations}）登记为 Boot 的"数据库初始化器"：Boot 的
 * {@code DatabaseInitializationDependencyConfigurer} 会让所有"依赖数据库初始化"的 bean（JdbcTemplate /
 * NamedParameterJdbcTemplate、EntityManagerFactory、标注 {@code @DependsOnDatabaseInitialization} 的 bean，以及经
 * JdbcTemplate 间接依赖的 Modulith JDBC 事件登记表等）在它之后初始化，无需逐类型配置 depends-on。
 * <p>经 {@code META-INF/spring.factories} 注册。flyway-core 为 common-core 的 optional 依赖：不在类路径上时不探测。
 */
public class ModuleMigrationsDatabaseInitializerDetector implements DatabaseInitializerDetector {

    private static final String FLYWAY = "org.flywaydb.core.Flyway";

    @Override
    public Set<String> detect(ConfigurableListableBeanFactory beanFactory) {
        if (!ClassUtils.isPresent(FLYWAY, beanFactory.getBeanClassLoader())) {
            return Set.of();
        }
        return Set.of(beanFactory.getBeanNamesForType(ModuleMigrations.class, false, false));
    }
}
