package com.bankace.iam.infra.user;

import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** 角色与权限矩阵查询：多角色时同一模块取最高等级。 */
@Service
public class PermissionService {
    private final JdbcTemplate jdbc;

    public PermissionService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<String> rolesOf(String userId) {
        return jdbc.queryForList("SELECT role_code FROM iam.iam_user_role WHERE user_id = ? ORDER BY role_code",
                String.class, userId);
    }

    /** 只返回等级高于 NONE 的模块（未列出 = NONE）。 */
    public Map<Module, PermissionLevel> permissionsOf(List<String> roles) {
        Map<Module, PermissionLevel> result = new EnumMap<>(Module.class);
        if (roles.isEmpty()) {
            return result;
        }
        String in = String.join(",", roles.stream().map(r -> "?").toList());
        jdbc.query("SELECT module, level FROM iam.iam_role_permission WHERE role_code IN (" + in + ")", rs -> {
            Module m = Module.valueOf(rs.getString("module"));
            PermissionLevel l = PermissionLevel.valueOf(rs.getString("level"));
            if (l != PermissionLevel.NONE) {
                result.merge(m, l, (a, b) -> a.atLeast(b) ? a : b);
            }
        }, roles.toArray());
        return result;
    }

    public record RoleMatrix(String role, String roleName, Map<Module, PermissionLevel> permissions) {}

    /** 全部角色的完整矩阵（7 个模块全列，缺省 NONE）。 */
    public List<RoleMatrix> matrix() {
        Map<String, RoleMatrix> out = new java.util.LinkedHashMap<>();
        jdbc.query("SELECT code, name FROM iam.iam_role ORDER BY code", rs -> {
            out.put(rs.getString("code"),
                    new RoleMatrix(rs.getString("code"), rs.getString("name"), allNone()));
        });
        jdbc.query("SELECT role_code, module, level FROM iam.iam_role_permission", rs -> {
            RoleMatrix m = out.get(rs.getString("role_code"));
            if (m != null) {
                m.permissions().put(Module.valueOf(rs.getString("module")), PermissionLevel.valueOf(rs.getString("level")));
            }
        });
        return List.copyOf(out.values());
    }

    public static Map<Module, PermissionLevel> allNone() {
        Map<Module, PermissionLevel> m = new EnumMap<>(Module.class);
        for (Module x : Module.values()) {
            m.put(x, PermissionLevel.NONE);
        }
        return m;
    }
}
