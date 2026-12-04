package com.bankace.iam.user;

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
        return jdbc.queryForList("SELECT role_code FROM iam_user_role WHERE user_id = ? ORDER BY role_code",
                String.class, userId);
    }

    /** 只返回等级高于 NONE 的模块（未列出 = NONE）。 */
    public Map<Module, PermissionLevel> permissionsOf(List<String> roles) {
        Map<Module, PermissionLevel> result = new EnumMap<>(Module.class);
        if (roles.isEmpty()) {
            return result;
        }
        String in = String.join(",", roles.stream().map(r -> "?").toList());
        jdbc.query("SELECT module, level FROM iam_role_permission WHERE role_code IN (" + in + ")", rs -> {
            Module m = Module.valueOf(rs.getString("module"));
            PermissionLevel l = PermissionLevel.valueOf(rs.getString("level"));
            if (l != PermissionLevel.NONE) {
                result.merge(m, l, (a, b) -> a.atLeast(b) ? a : b);
            }
        }, roles.toArray());
        return result;
    }
}
