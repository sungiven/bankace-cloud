package com.bankace.common.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;

class ModuleMigrationsIT {

    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16");

    static DataSource ds;
    static JdbcTemplate jdbc;

    @BeforeAll
    static void start() {
        PG.start();
        ds = new DriverManagerDataSource(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
        jdbc = new JdbcTemplate(ds);
    }

    private static void run() {
        ModuleMigrationProperties props = new ModuleMigrationProperties();
        props.setModules(List.of(
                new ModuleMigrationProperties.Module("a", "a", List.of("classpath:db/test-a")),
                new ModuleMigrationProperties.Module("b", "b", List.of("classpath:db/test-b"))));
        new ModuleMigrations(ds, props).afterPropertiesSet();
    }

    private static long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }

    private static boolean tableExists(String schema, String table) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from information_schema.tables where table_schema = ? and table_name = ?)",
                Boolean.class, schema, table));
    }

    @Test
    void modulesWithSameVersionMigrateIndependently() {
        run(); // 两个模块 a(schema a)、b(schema b)
        assertThat(count("select count(*) from a.flyway_schema_history where version='2'")).isEqualTo(1);
        assertThat(count("select count(*) from b.flyway_schema_history where version='2'")).isEqualTo(1);
        assertThat(tableExists("a", "a_tab")).isTrue();
        assertThat(tableExists("b", "b_tab")).isTrue();
        // createSchemas(true) 建 schema 时 Flyway 会额外记一行 type='SCHEMA'（version 为空）的标记行，
        // 故按版本化迁移行计数，并另断言总行数在重跑前后不变。
        long totalBefore = count("select count(*) from a.flyway_schema_history");
        run(); // 再跑一次：幂等，不报错，历史行数不变
        assertThat(count("select count(*) from a.flyway_schema_history where version is not null")).isEqualTo(1);
        assertThat(count("select count(*) from a.flyway_schema_history")).isEqualTo(totalBefore);
    }

    @Test
    void invalidSchemaNameIsRejected() {
        ModuleMigrationProperties props = new ModuleMigrationProperties();
        props.setModules(List.of(new ModuleMigrationProperties.Module("x", "Bad-Schema", List.of("classpath:db/test-a"))));
        assertThatThrownBy(() -> new ModuleMigrations(ds, props).afterPropertiesSet())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Bad-Schema");
    }

    @Test
    void autoConfigurationRegistersModuleMigrationsOnlyWhenModulesConfigured() {
        ApplicationContextRunner runner = new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class,
                        ModuleMigrationsAutoConfiguration.class))
                .withPropertyValues("spring.datasource.url=" + PG.getJdbcUrl(),
                        "spring.datasource.username=" + PG.getUsername(),
                        "spring.datasource.password=" + PG.getPassword());
        runner.run(ctx -> assertThat(ctx).doesNotHaveBean("moduleMigrations"));
        runner.withPropertyValues("bankace.flyway.modules[0].name=c", "bankace.flyway.modules[0].schema=c",
                        "bankace.flyway.modules[0].locations=classpath:db/test-a")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed().hasBean("moduleMigrations");
                    assertThat(tableExists("c", "a_tab")).isTrue();
                });
    }
}
