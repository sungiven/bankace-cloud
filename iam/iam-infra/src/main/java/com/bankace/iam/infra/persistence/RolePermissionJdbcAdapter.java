package com.bankace.iam.infra.persistence;

import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.iam.application.port.RolePermissionRepository;
import com.bankace.iam.domain.permission.PermissionGrant;
import com.bankace.iam.domain.permission.Role;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** 角色与权限矩阵（iam_role / iam_role_permission）的 JDBC 适配器。 */
@Repository
public class RolePermissionJdbcAdapter implements RolePermissionRepository {
    private final JdbcTemplate jdbc;

    public RolePermissionJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<PermissionGrant<Module, PermissionLevel>> grantsOf(List<String> roles) {
        String in = String.join(",", roles.stream().map(r -> "?").toList());
        return jdbc.query("SELECT role_code, module, level FROM iam.iam_role_permission WHERE role_code IN (" + in + ")",
                (rs, i) -> grant(rs), roles.toArray());
    }

    @Override
    public List<Role> allRoles() {
        return jdbc.query("SELECT code, name FROM iam.iam_role ORDER BY code",
                (rs, i) -> new Role(rs.getString("code"), rs.getString("name")));
    }

    @Override
    public List<PermissionGrant<Module, PermissionLevel>> allGrants() {
        return jdbc.query("SELECT role_code, module, level FROM iam.iam_role_permission", (rs, i) -> grant(rs));
    }

    private static PermissionGrant<Module, PermissionLevel> grant(ResultSet rs) throws SQLException {
        return new PermissionGrant<>(rs.getString("role_code"), Module.valueOf(rs.getString("module")),
                PermissionLevel.valueOf(rs.getString("level")));
    }
}
