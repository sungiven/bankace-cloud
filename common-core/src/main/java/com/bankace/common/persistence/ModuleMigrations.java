package com.bankace.common.persistence;

import java.util.List;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;

/**
 * 按模块执行 Flyway：每个模块一个 Flyway 实例，{@code schemas/defaultSchema} 均为模块 schema
 * （不存在则创建），历史表 {@code <schema>.flyway_schema_history}。容器初始化本 bean 时按配置顺序依次迁移；
 * 自动配置让 {@code entityManagerFactory} 与 JdbcTemplate 依赖本 bean，保证先迁移后访问。
 */
public class ModuleMigrations implements InitializingBean {
    private static final Logger log = LoggerFactory.getLogger(ModuleMigrations.class);

    static final String HISTORY_TABLE = "flyway_schema_history";

    private final DataSource dataSource;
    private final ModuleMigrationProperties props;

    public ModuleMigrations(DataSource dataSource, ModuleMigrationProperties props) {
        this.dataSource = dataSource;
        this.props = props;
    }

    @Override
    public void afterPropertiesSet() {
        for (ModuleMigrationProperties.Module m : props.getModules()) {
            String what = "bankace.flyway.modules[" + m.name() + "]";
            String schema = SchemaNames.require(m.schema(), what);
            List<String> locations = m.locations() == null ? List.of() : m.locations();
            if (locations.isEmpty()) {
                throw new IllegalArgumentException(what + " 未配置 locations");
            }
            MigrateResult result = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(schema)
                    .defaultSchema(schema)
                    .createSchemas(true)
                    .table(HISTORY_TABLE)
                    .locations(locations.toArray(String[]::new))
                    .load()
                    .migrate();
            log.info("模块 {} 迁移完成：schema={}，本次执行 {} 个脚本", m.name(), schema, result.migrationsExecuted);
        }
    }
}
