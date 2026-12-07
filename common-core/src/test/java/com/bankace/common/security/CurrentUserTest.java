package com.bankace.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bankace.common.error.BusinessException;
import com.bankace.common.error.CommonErrorCode;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class CurrentUserTest {
    private static Jwt jwt(Map<String, Object> extra) {
        Jwt.Builder b = Jwt.withTokenValue("t").header("alg", "RS256").subject("u1")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60));
        extra.forEach(b::claim);
        return b.build();
    }

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    @Test void currentUserFromJwtDefaultsMissingModulesToNone() {
        CurrentUser u = CurrentUser.fromJwt(jwt(Map.of("username", "alice", "name", "Alice",
                "roles", List.of("DEALER", "TRADER"), "perms", Map.of("TREASURY", "OPERATE"))));
        assertThat(u.userId()).isEqualTo("u1");
        assertThat(u.username()).isEqualTo("alice");
        assertThat(u.primaryRole()).isEqualTo("DEALER");
        assertThat(u.levelOf(Module.TREASURY)).isEqualTo(PermissionLevel.OPERATE);
        assertThat(u.levelOf(Module.COMPLIANCE)).isEqualTo(PermissionLevel.NONE);
    }

    @Test void displayNamePrefersNameThenUsernameThenUserId() {
        assertThat(CurrentUser.fromJwt(jwt(Map.of("username", "alice", "name", "Alice"))).displayName())
                .isEqualTo("Alice");
        assertThat(CurrentUser.fromJwt(jwt(Map.of("username", "alice", "name", "  "))).displayName())
                .isEqualTo("alice");
        assertThat(CurrentUser.fromJwt(jwt(Map.of("username", "alice"))).displayName()).isEqualTo("alice");
        assertThat(CurrentUser.fromJwt(jwt(Map.of())).displayName()).isEqualTo("u1");
    }

    @Test void missingRolesAndPermsAreTolerated() {
        CurrentUser u = CurrentUser.fromJwt(jwt(Map.of()));
        assertThat(u.roles()).isEmpty();
        assertThat(u.primaryRole()).isNull();
        assertThat(u.levelOf(Module.SYSTEM)).isEqualTo(PermissionLevel.NONE);
    }

    @Test void unknownModuleOrLevelInPermsIsIgnored() {
        CurrentUser u = CurrentUser.fromJwt(jwt(Map.of("perms", Map.of("BOGUS", "ADMIN", "WEALTH", "VIEW"))));
        assertThat(u.permissions()).containsOnlyKeys(Module.WEALTH);
    }

    @Test void currentThrows4010WithoutAuthentication() {
        assertThatThrownBy(CurrentUsers::current).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.getCode()).isEqualTo(CommonErrorCode.UNAUTHENTICATED));
    }

    @Test void currentReadsJwtAuthentication() {
        Jwt j = jwt(Map.of("username", "bob"));
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(j));
        assertThat(CurrentUsers.current().username()).isEqualTo("bob");
    }
}
