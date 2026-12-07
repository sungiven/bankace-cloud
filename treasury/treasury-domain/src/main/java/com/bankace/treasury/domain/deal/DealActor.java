package com.bankace.treasury.domain.deal;

/**
 * 成交经办 / 复核人（纯值，由应用层从登录用户换算）。
 *
 * @param userId 用户 id（JWT sub）
 * @param name   展示名（原样取登录用户 name）
 * @param role   审计用主角色；无角色时应用层传 {@link #UNKNOWN_ROLE}
 */
public record DealActor(String userId, String name, String role) {
    public static final String UNKNOWN_ROLE = "UNKNOWN";
}
