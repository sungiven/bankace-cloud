package com.bankace.common.security;

/** 权限等级，按声明顺序（ordinal）递增。 */
public enum PermissionLevel {
    NONE, VIEW, OPERATE, APPROVE, ADMIN;

    public boolean atLeast(PermissionLevel required) {
        return ordinal() >= required.ordinal();
    }
}
