package com.bankace.iam.domain.permission;

/** 角色在某模块上的授权等级（权限矩阵中的一格）。 */
public record PermissionGrant<M extends Enum<M>, L extends Enum<L>>(String role, M module, L level) {}
