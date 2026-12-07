package com.bankace.common.persistence;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 按模块 Flyway 配置（{@code bankace.flyway.modules}）。每个模块迁移到自己的 schema，
 * 各自一张 {@code flyway_schema_history}，因此不同模块可使用相同版本号互不冲突。
 */
@ConfigurationProperties("bankace.flyway")
public class ModuleMigrationProperties {

    /**
     * @param name      模块名（日志 / 报错用）
     * @param schema    目标 schema，须匹配 {@code [a-z_]+}
     * @param locations Flyway 脚本位置
     */
    public record Module(String name, String schema, List<String> locations) {}

    private List<Module> modules = new ArrayList<>();

    public List<Module> getModules() { return modules; }
    public void setModules(List<Module> modules) { this.modules = modules; }
}
