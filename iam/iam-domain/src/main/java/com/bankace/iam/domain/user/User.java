package com.bankace.iam.domain.user;

import java.util.List;

/**
 * 用户（领域对象，纯 Java）。持久化映射见 {@code infra.persistence.UserJpaEntity}。
 *
 * @param id           用户 ID（JWT sub）
 * @param username     登录名
 * @param name         显示名
 * @param roles        角色编码（按编码升序）
 * @param active       是否启用（状态 ACTIVE）
 * @param passwordHash 密码哈希；尚未设置时为 null
 */
public record User(String id, String username, String name, List<String> roles, boolean active,
                   String passwordHash) {

    public User {
        roles = roles == null ? List.of() : List.copyOf(roles);
    }

    public boolean hasPassword() {
        return passwordHash != null;
    }
}
