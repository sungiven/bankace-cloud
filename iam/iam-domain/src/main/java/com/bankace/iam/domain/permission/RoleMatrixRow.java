package com.bankace.iam.domain.permission;

import java.util.Map;

/** 权限矩阵中一个角色的完整行（全部模块，缺省为最低等级）。 */
public record RoleMatrixRow<M extends Enum<M>, L extends Enum<L>>(String role, String roleName,
                                                                  Map<M, L> permissions) {}
