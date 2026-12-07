package com.bankace.iam.application.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bankace.common.error.BusinessException;
import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.iam.application.permission.PermissionQueryService;
import com.bankace.iam.application.port.IssuedToken;
import com.bankace.iam.application.port.LoginAttemptCounter;
import com.bankace.iam.application.port.LoginLogEntry;
import com.bankace.iam.application.port.LoginLogRepository;
import com.bankace.iam.application.port.PasswordVerifier;
import com.bankace.iam.application.port.RefreshTokenStore;
import com.bankace.iam.application.port.RevocationRegistry;
import com.bankace.iam.application.port.RolePermissionRepository;
import com.bankace.iam.application.port.TokenIssuer;
import com.bankace.iam.application.port.UserRepository;
import com.bankace.iam.domain.IamErrorCode;
import com.bankace.iam.domain.auth.LoginLockoutPolicy;
import com.bankace.iam.domain.permission.PermissionGrant;
import com.bankace.iam.domain.permission.Role;
import com.bankace.iam.domain.user.User;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** 用内存假端口测试登录/刷新/登出用例（不起 Spring）。 */
class AuthServiceTest {
    static final String PASSWORD = "secret";

    // ---- 内存假端口 ----
    static class FakeUsers implements UserRepository {
        final Map<String, User> byId = new HashMap<>();
        final Map<String, Instant> lastLogin = new HashMap<>();

        void add(User u) { byId.put(u.id(), u); }

        @Override public Optional<User> findByUsername(String username) {
            return byId.values().stream().filter(u -> u.username().equals(username)).findFirst();
        }

        @Override public Optional<User> findById(String id) { return Optional.ofNullable(byId.get(id)); }

        @Override public void recordLogin(String userId, Instant at) { lastLogin.put(userId, at); }
    }

    static class FakeLogs implements LoginLogRepository {
        final List<LoginLogEntry> entries = new ArrayList<>();

        @Override public void record(LoginLogEntry entry) { entries.add(entry); }

        LoginLogEntry last() { return entries.get(entries.size() - 1); }
    }

    static class FakePasswords implements PasswordVerifier {
        int dummyChecks;

        @Override public boolean matches(String raw, String hash) { return ("hash:" + raw).equals(hash); }

        @Override public void matchDummy(String raw) { dummyChecks++; }
    }

    static class FakeCounter implements LoginAttemptCounter {
        final Map<String, Long> counts = new HashMap<>();

        @Override public long acquire(String username) { return counts.merge(username, 1L, Long::sum); }

        @Override public void reset(String username) { counts.remove(username); }
    }

    static class FakeRefresh implements RefreshTokenStore {
        final Map<String, String> tokens = new HashMap<>();
        int seq;

        @Override public String issue(String userId) {
            String t = "rt-" + (++seq);
            tokens.put(t, userId);
            return t;
        }

        @Override public Optional<String> consume(String token) { return Optional.ofNullable(tokens.remove(token)); }

        @Override public void revokeIfOwnedBy(String token, String userId) {
            if (token != null && userId.equals(tokens.get(token))) {
                tokens.remove(token);
            }
        }
    }

    static class FakeRevocations implements RevocationRegistry {
        final Map<String, Duration> revoked = new HashMap<>();

        @Override public void revoke(String jti, Duration ttl) { revoked.put(jti, ttl); }
    }

    static class FakeTokens implements TokenIssuer {
        User lastUser;
        Map<Module, PermissionLevel> lastPerms;

        @Override public IssuedToken issue(User user, Map<Module, PermissionLevel> permissions) {
            lastUser = user;
            lastPerms = permissions;
            return new IssuedToken("at-" + user.id(), "jti-1", Instant.now().plusSeconds(900));
        }
    }

    static class FakeGrants implements RolePermissionRepository {
        @Override public List<PermissionGrant<Module, PermissionLevel>> grantsOf(List<String> roles) {
            return allGrants().stream().filter(g -> roles.contains(g.role())).toList();
        }

        @Override public List<Role> allRoles() { return List.of(new Role("TRADER", "交易员")); }

        @Override public List<PermissionGrant<Module, PermissionLevel>> allGrants() {
            return List.of(new PermissionGrant<>("TRADER", Module.TREASURY, PermissionLevel.OPERATE),
                    new PermissionGrant<>("TRADER", Module.COMPLIANCE, PermissionLevel.NONE));
        }
    }

    final FakeUsers users = new FakeUsers();
    final FakeLogs logs = new FakeLogs();
    final FakePasswords passwords = new FakePasswords();
    final FakeCounter counter = new FakeCounter();
    final FakeRefresh refresh = new FakeRefresh();
    final FakeRevocations revocations = new FakeRevocations();
    final FakeTokens tokens = new FakeTokens();
    final AuthService auth = new AuthService(users, logs, passwords, counter, refresh, revocations, tokens,
            new PermissionQueryService(new FakeGrants()), LoginLockoutPolicy.DEFAULT);

    AuthServiceTest() {
        users.add(new User("U-1", "chenming", "陈明", List.of("TRADER"), true, "hash:" + PASSWORD));
        users.add(new User("U-2", "zhouli", "周丽", List.of("TRADER"), false, "hash:" + PASSWORD));
        users.add(new User("U-3", "nopass", "无密码", List.of(), true, null));
    }

    private static IamErrorCode codeOf(Throwable t) {
        return (IamErrorCode) ((BusinessException) t).getCode();
    }

    @Test
    void successfulLoginIssuesTokensResetsCounterAndLogs() {
        counter.acquire("chenming");
        LoginResult r = auth.login("chenming", PASSWORD, "10.0.0.1", "ua");
        assertThat(r.accessToken()).isEqualTo("at-U-1");
        assertThat(r.tokenType()).isEqualTo("Bearer");
        assertThat(r.expiresIn()).isBetween(890L, 900L);
        assertThat(refresh.tokens).containsEntry(r.refreshToken(), "U-1");
        assertThat(tokens.lastPerms).containsExactly(Map.entry(Module.TREASURY, PermissionLevel.OPERATE));
        assertThat(counter.counts).doesNotContainKey("chenming");
        assertThat(users.lastLogin).containsKey("U-1");
        assertThat(logs.last()).isEqualTo(new LoginLogEntry("chenming", "10.0.0.1", "ua", true, null));
    }

    @Test
    void wrongPasswordIsBadCredentialsCountsAttemptAndLogs() {
        assertThatThrownBy(() -> auth.login("chenming", "bad", "ip", "ua"))
                .satisfies(t -> assertThat(codeOf(t)).isEqualTo(IamErrorCode.BAD_CREDENTIALS));
        assertThat(counter.counts).containsEntry("chenming", 1L);
        assertThat(logs.last()).isEqualTo(new LoginLogEntry("chenming", "ip", "ua", false, "BAD_CREDENTIALS"));
        assertThat(users.lastLogin).isEmpty();
    }

    @Test
    void unknownUserAndUserWithoutPasswordDoDummyCheckAndAreBadCredentials() {
        assertThatThrownBy(() -> auth.login("ghost", "x", "ip", "ua"))
                .satisfies(t -> assertThat(codeOf(t)).isEqualTo(IamErrorCode.BAD_CREDENTIALS));
        assertThatThrownBy(() -> auth.login("nopass", "x", "ip", "ua"))
                .satisfies(t -> assertThat(codeOf(t)).isEqualTo(IamErrorCode.BAD_CREDENTIALS));
        assertThat(passwords.dummyChecks).isEqualTo(2);
    }

    @Test
    void disabledUserIsRejectedAfterPasswordCheck() {
        assertThatThrownBy(() -> auth.login("zhouli", PASSWORD, "ip", "ua"))
                .satisfies(t -> assertThat(codeOf(t)).isEqualTo(IamErrorCode.USER_DISABLED));
        assertThat(logs.last().failureReason()).isEqualTo("USER_DISABLED");
    }

    @Test
    void fiveFailuresLockAccountEvenWithCorrectPassword() {
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> auth.login("chenming", "bad", "ip", "ua"))
                    .satisfies(t -> assertThat(codeOf(t)).isEqualTo(IamErrorCode.BAD_CREDENTIALS));
        }
        assertThatThrownBy(() -> auth.login("chenming", PASSWORD, "ip", "ua"))
                .satisfies(t -> assertThat(codeOf(t)).isEqualTo(IamErrorCode.ACCOUNT_LOCKED));
        assertThat(logs.last().failureReason()).isEqualTo("ACCOUNT_LOCKED");
        assertThat(tokens.lastUser).isNull();
    }

    @Test
    void refreshRotatesTokenAndRejectsReuse() {
        String rt = auth.login("chenming", PASSWORD, "ip", "ua").refreshToken();
        LoginResult r = auth.refresh(rt);
        assertThat(r.refreshToken()).isNotEqualTo(rt);
        assertThatThrownBy(() -> auth.refresh(rt))
                .satisfies(t -> assertThat(codeOf(t)).isEqualTo(IamErrorCode.INVALID_REFRESH_TOKEN));
    }

    @Test
    void refreshForDisabledUserIsUserDisabled() {
        String rt = refresh.issue("U-2");
        assertThatThrownBy(() -> auth.refresh(rt))
                .satisfies(t -> assertThat(codeOf(t)).isEqualTo(IamErrorCode.USER_DISABLED));
    }

    @Test
    void logoutRevokesJtiWithRemainingTtlAndOwnRefreshOnly() {
        String own = refresh.issue("U-1");
        String other = refresh.issue("U-2");
        auth.logout("jti-9", Instant.now().plusSeconds(600), "U-1", own);
        auth.logout("jti-10", null, "U-1", other);
        assertThat(revocations.revoked.get("jti-9").toSeconds()).isBetween(598L, 600L);
        assertThat(revocations.revoked.get("jti-10")).isEqualTo(Duration.ofSeconds(1));
        assertThat(refresh.tokens).doesNotContainKey(own).containsKey(other);
    }

    @Test
    void logoutOfExpiredTokenStillRevokesForAtLeastOneSecond() {
        auth.logout("jti-old", Instant.now().minusSeconds(30), "U-1", null);
        assertThat(revocations.revoked.get("jti-old")).isEqualTo(Duration.ofSeconds(1));
    }
}
