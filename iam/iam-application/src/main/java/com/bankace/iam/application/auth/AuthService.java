package com.bankace.iam.application.auth;

import com.bankace.common.error.BusinessException;
import com.bankace.iam.application.permission.PermissionQueryService;
import com.bankace.iam.application.port.IssuedToken;
import com.bankace.iam.application.port.LoginAttemptCounter;
import com.bankace.iam.application.port.LoginLogEntry;
import com.bankace.iam.application.port.LoginLogRepository;
import com.bankace.iam.application.port.PasswordVerifier;
import com.bankace.iam.application.port.RefreshTokenStore;
import com.bankace.iam.application.port.RevocationRegistry;
import com.bankace.iam.application.port.TokenIssuer;
import com.bankace.iam.application.port.UserRepository;
import com.bankace.iam.domain.IamErrorCode;
import com.bankace.iam.domain.auth.LoginLockoutPolicy;
import com.bankace.iam.domain.user.User;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Service;

/** 用例：登录、刷新、登出。刻意不加类级事务：失败路径抛异常时登录日志仍须落库。 */
@Service
public class AuthService {
    private final UserRepository users;
    private final LoginLogRepository logs;
    private final PasswordVerifier passwords;
    private final LoginAttemptCounter attempts;
    private final RefreshTokenStore refreshStore;
    private final RevocationRegistry revocations;
    private final TokenIssuer tokens;
    private final PermissionQueryService permissions;
    private final LoginLockoutPolicy lockout;

    public AuthService(UserRepository users, LoginLogRepository logs, PasswordVerifier passwords,
            LoginAttemptCounter attempts, RefreshTokenStore refreshStore, RevocationRegistry revocations,
            TokenIssuer tokens, PermissionQueryService permissions, LoginLockoutPolicy lockout) {
        this.users = users;
        this.logs = logs;
        this.passwords = passwords;
        this.attempts = attempts;
        this.refreshStore = refreshStore;
        this.revocations = revocations;
        this.tokens = tokens;
        this.permissions = permissions;
        this.lockout = lockout;
    }

    public LoginResult login(String username, String password, String ip, String userAgent) {
        if (!lockout.permits(attempts.acquire(username))) {
            throw fail(username, ip, userAgent, "ACCOUNT_LOCKED", IamErrorCode.ACCOUNT_LOCKED, "账号已锁定，请稍后再试");
        }
        User user = users.findByUsername(username).orElse(null);
        if (user == null || !user.hasPassword()) {
            passwords.matchDummy(password);
            throw fail(username, ip, userAgent, "BAD_CREDENTIALS", IamErrorCode.BAD_CREDENTIALS, "用户名或密码错误");
        }
        if (!passwords.matches(password, user.passwordHash())) {
            throw fail(username, ip, userAgent, "BAD_CREDENTIALS", IamErrorCode.BAD_CREDENTIALS, "用户名或密码错误");
        }
        if (!user.active()) {
            throw fail(username, ip, userAgent, "USER_DISABLED", IamErrorCode.USER_DISABLED, "账号已停用");
        }
        attempts.reset(username);
        LoginResult result = issueFor(user);
        users.recordLogin(user.id(), Instant.now());
        logs.record(new LoginLogEntry(username, ip, userAgent, true, null));
        return result;
    }

    /**
     * 刷新：原子消费旧 refresh（并发下仅一个成功），按当前角色/权限与用户状态重新签发。
     * 无效/已用 → IAM-1004；用户已停用 → IAM-1002（旧令牌已被消费）。
     */
    public LoginResult refresh(String refreshToken) {
        String userId = refreshStore.consume(refreshToken)
                .orElseThrow(() -> new BusinessException(IamErrorCode.INVALID_REFRESH_TOKEN, "刷新令牌无效或已过期"));
        User user = users.findById(userId)
                .orElseThrow(() -> new BusinessException(IamErrorCode.INVALID_REFRESH_TOKEN, "刷新令牌无效或已过期"));
        if (!user.active()) {
            throw new BusinessException(IamErrorCode.USER_DISABLED, "账号已停用");
        }
        return issueFor(user);
    }

    /** 登出：吊销当前 access（jti，TTL=剩余秒数，至少 1）并删除所属 refresh。 */
    public void logout(String jti, Instant exp, String userId, String refreshToken) {
        if (jti != null) {
            long ttl = exp == null ? 1 : Math.max(1, Duration.between(Instant.now(), exp).toSeconds());
            revocations.revoke(jti, Duration.ofSeconds(ttl));
        }
        refreshStore.revokeIfOwnedBy(refreshToken, userId);
    }

    private LoginResult issueFor(User user) {
        IssuedToken t = tokens.issue(user, permissions.effectivePermissions(user.roles()));
        long expiresIn = Duration.between(Instant.now(), t.expiresAt()).toSeconds();
        return new LoginResult(t.token(), refreshStore.issue(user.id()), "Bearer", expiresIn);
    }

    private BusinessException fail(String username, String ip, String ua, String reason,
            IamErrorCode code, String message) {
        logs.record(new LoginLogEntry(username, ip, ua, false, reason));
        return new BusinessException(code, message);
    }
}
