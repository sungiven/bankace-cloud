package com.bankace.iam.infra.auth;

import com.bankace.common.error.BusinessException;
import com.bankace.common.security.RevocationKeys;
import com.bankace.iam.infra.jwt.IssuedToken;
import com.bankace.iam.infra.jwt.JwtTokenService;
import com.bankace.iam.infra.user.PermissionService;
import com.bankace.iam.infra.user.UserEntity;
import com.bankace.iam.infra.user.UserRepository;
import java.time.Duration;
import java.time.Instant;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** 登录。刻意不加类级事务：失败路径抛异常时登录日志仍须落库。 */
@Service
public class AuthService {
    public record LoginResult(String accessToken, String refreshToken, String tokenType, long expiresIn) {}

    private final UserRepository users;
    private final LoginLogRepository logs;
    private final PasswordEncoder encoder;
    private final PermissionService permissions;
    private final JwtTokenService tokens;
    private final RefreshTokenStore refreshStore;
    private final LoginAttemptGuard attempts;
    private final StringRedisTemplate redis;
    private final String dummyHash;

    public AuthService(UserRepository users, LoginLogRepository logs, PasswordEncoder encoder,
            PermissionService permissions, JwtTokenService tokens, RefreshTokenStore refreshStore,
            LoginAttemptGuard attempts, StringRedisTemplate redis) {
        this.redis = redis;
        this.users = users;
        this.logs = logs;
        this.encoder = encoder;
        this.permissions = permissions;
        this.tokens = tokens;
        this.refreshStore = refreshStore;
        this.attempts = attempts;
        this.dummyHash = encoder.encode("dummy-password-for-timing-equalization");
    }

    public LoginResult login(String username, String password, String ip, String userAgent) {
        if (!attempts.tryAcquire(username)) {
            throw fail(username, ip, userAgent, "ACCOUNT_LOCKED", IamErrorCode.ACCOUNT_LOCKED, "账号已锁定，请稍后再试");
        }
        UserEntity user = users.findByUsername(username).orElse(null);
        if (user == null || user.getPasswordHash() == null) {
            // 与真实用户同样耗时地做一次 BCrypt，避免通过响应时间枚举用户
            encoder.matches(password, dummyHash);
            throw fail(username, ip, userAgent, "BAD_CREDENTIALS", IamErrorCode.BAD_CREDENTIALS, "用户名或密码错误");
        }
        if (!encoder.matches(password, user.getPasswordHash())) {
            throw fail(username, ip, userAgent, "BAD_CREDENTIALS", IamErrorCode.BAD_CREDENTIALS, "用户名或密码错误");
        }
        if (!user.isActive()) {
            throw fail(username, ip, userAgent, "USER_DISABLED", IamErrorCode.USER_DISABLED, "账号已停用");
        }
        attempts.reset(username);
        LoginResult result = issueFor(user);
        user.setLastLoginAt(Instant.now());
        users.save(user);
        logs.save(new LoginLogEntity(username, ip, userAgent, true, null));
        return result;
    }

    /**
     * 刷新：GETDEL 消费旧 refresh（并发下仅一个成功），按当前角色/权限与用户状态重新签发。
     * 无效/已用 → IAM-1004；用户已停用 → IAM-1002（旧令牌已被消费）。
     */
    public LoginResult refresh(String refreshToken) {
        String userId = refreshStore.consume(refreshToken);
        if (userId == null) {
            throw new BusinessException(IamErrorCode.INVALID_REFRESH_TOKEN, "刷新令牌无效或已过期");
        }
        UserEntity user = users.findById(userId)
                .orElseThrow(() -> new BusinessException(IamErrorCode.INVALID_REFRESH_TOKEN, "刷新令牌无效或已过期"));
        if (!user.isActive()) {
            throw new BusinessException(IamErrorCode.USER_DISABLED, "账号已停用");
        }
        return issueFor(user);
    }

    /** 登出：吊销当前 access（jti，TTL=剩余秒数，至少 1）并删除所属 refresh。 */
    public void logout(String jti, Instant exp, String userId, String refreshToken) {
        if (jti != null) {
            long ttl = exp == null ? 1 : Math.max(1, Duration.between(Instant.now(), exp).toSeconds());
            redis.opsForValue().set(RevocationKeys.revokedJti(jti), "1", Duration.ofSeconds(ttl));
        }
        refreshStore.revokeIfOwnedBy(refreshToken, userId);
    }

    private LoginResult issueFor(UserEntity user) {
        var roles = permissions.rolesOf(user.getId());
        IssuedToken t = tokens.issue(user, roles, permissions.permissionsOf(roles));
        long expiresIn = Duration.between(Instant.now(), t.expiresAt()).toSeconds();
        return new LoginResult(t.token(), refreshStore.issue(user.getId()), "Bearer", expiresIn);
    }

    private BusinessException fail(String username, String ip, String ua, String reason,
            IamErrorCode code, String message) {
        logs.save(new LoginLogEntity(username, ip, ua, false, reason));
        return new BusinessException(code, message);
    }
}
