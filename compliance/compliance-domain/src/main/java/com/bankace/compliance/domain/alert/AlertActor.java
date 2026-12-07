package com.bankace.compliance.domain.alert;

/**
 * 处置告警的操作人（纯值，由应用层从登录用户换算）。
 *
 * @param id          用户 id（JWT sub）
 * @param displayName 审计展示名
 * @param role        主角色；可空（审计记为 UNKNOWN）
 * @param admin       是否合规管理员（可处置他人受理的告警）
 */
public record AlertActor(String id, String displayName, String role, boolean admin) {}
