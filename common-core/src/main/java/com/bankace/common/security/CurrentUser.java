package com.bankace.common.security;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.security.oauth2.jwt.Jwt;

/** 当前登录用户（由 JWT claims 还原）：sub、username、name、roles(List)、perms(Map&lt;模块,等级&gt;)。 */
public record CurrentUser(String userId, String username, String name, List<String> roles,
                          Map<Module, PermissionLevel> permissions) {

    public PermissionLevel levelOf(Module m) {
        return permissions.getOrDefault(m, PermissionLevel.NONE);
    }

    /** 审计展示名：优先 name（显示名，与 Treasury 留痕一致），为空白时回退 username，再回退 userId。 */
    public String displayName() {
        if (name != null && !name.isBlank()) return name;
        if (username != null && !username.isBlank()) return username;
        return userId;
    }

    public String primaryRole() {
        return roles.isEmpty() ? null : roles.get(0);
    }

    public static CurrentUser fromJwt(Jwt jwt) {
        List<String> roles = jwt.getClaimAsStringList("roles");
        Map<Module, PermissionLevel> perms = new EnumMap<>(Module.class);
        Map<String, Object> raw = jwt.getClaimAsMap("perms");
        if (raw != null) {
            raw.forEach((k, v) -> {
                try {
                    perms.put(Module.valueOf(k), PermissionLevel.valueOf(String.valueOf(v)));
                } catch (IllegalArgumentException ignored) {
                    // 未知模块/等级：忽略（等同 NONE）
                }
            });
        }
        return new CurrentUser(jwt.getSubject(), jwt.getClaimAsString("username"), jwt.getClaimAsString("name"),
                roles == null ? List.of() : List.copyOf(roles), Map.copyOf(perms));
    }
}
