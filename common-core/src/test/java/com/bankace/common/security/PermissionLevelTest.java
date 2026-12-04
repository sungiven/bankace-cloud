package com.bankace.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PermissionLevelTest {
    @Test void levelsAreOrdered() {
        assertThat(PermissionLevel.APPROVE.atLeast(PermissionLevel.OPERATE)).isTrue();
        assertThat(PermissionLevel.OPERATE.atLeast(PermissionLevel.OPERATE)).isTrue();
        assertThat(PermissionLevel.VIEW.atLeast(PermissionLevel.OPERATE)).isFalse();
        assertThat(PermissionLevel.ADMIN.atLeast(PermissionLevel.NONE)).isTrue();
    }
}
