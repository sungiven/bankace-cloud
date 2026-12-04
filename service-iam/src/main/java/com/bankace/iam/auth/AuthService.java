package com.bankace.iam.auth;

import com.bankace.common.error.BusinessException;
import com.bankace.iam.jwt.IssuedToken;
import com.bankace.iam.jwt.JwtTokenService;
import com.bankace.iam.user.PermissionService;
import com.bankace.iam.user.UserEntity;
import com.bankace.iam.user.UserRepository;
import java.time.Duration;
import java.time.Instant;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** 登录。刻意不加类级事务：失败路径抛异常时登录日志仍须落库。 */
@Service
public class AuthService {
    static final int MAX_FAILURES = 5;
    static final Duration LOCK_TTL = Duration.ofMinutes(15);

    public record LoginResult(String accessToken, String refreshToken, String tokenType, long expiresIn) {}

    private final UserRepository users;
    private final LoginLogRepository logs;
    private final PasswordEncoder encoder;
    private final PermissionService permissions;
    private final JwtTokenService tokens;
    private final RefreshTokenStore refreshStore;
    private final StringRedisTemplate redis;

    public AuthService(UserRepository users, LoginLogRepository logs, PasswordEncoder encoder,
            PermissionService permissions, JwtTokenService tokens, RefreshTokenStore refreshStore,
            StringRedisTemplate redis) {
        this.users = users;
        this.logs = logs;
        this.encoder = encoder;
        this.permissions = permissions;
        this.tokens = tokens;
        this.refreshStore = refreshStore;
        this.redis = redis;
    }

    public LoginResult login(String username, String password, String ip, String userAgent) {
        if (Boolean.TRUE.equals(redis.hasKey(lockKey(username)))) {
            throw fail(username, ip, userAgent, "ACCOUNT_LOCKED", IamErrorCode.ACCOUNT_LOCKED, "账号已锁定，请稍后再试");
        }
        UserEntity user = users.findByUsername(username).orElse(null);
        if (user == null || user.getPasswordHash() == null || !encoder.matches(password, user.getPasswordHash())) {
            recordFailureCount(username);
            throw fail(username, ip, userAgent, "BAD_CREDENTIALS", IamErrorCode.BAD_CREDENTIALS, "用户名或密码错误");
        }
        if (!user.isActive()) {
            throw fail(username, ip, userAgent, "USER_DISABLED", IamErrorCode.USER_DISABLED, "账号已停用");
        }
        redis.delete(failKey(username));
        var roles = permissions.rolesOf(user.getId());
        IssuedToken t = tokens.issue(user, roles, permissions.permissionsOf(roles));
        user.setLastLoginAt(Instant.now());
        users.save(user);
        logs.save(new LoginLogEntity(username, ip, userAgent, true, null));
        long expiresIn = Duration.between(Instant.now(), t.expiresAt()).toSeconds();
        return new LoginResult(t.token(), refreshStore.issue(user.getId()), "Bearer", expiresIn);
    }

    private BusinessException fail(String username, String ip, String ua, String reason,
            IamErrorCode code, String message) {
        logs.save(new LoginLogEntity(username, ip, ua, false, reason));
        return new BusinessException(code, message);
    }

    private void recordFailureCount(String username) {
        Long n = redis.opsForValue().increment(failKey(username));
        if (n != null && n == 1) {
            redis.expire(failKey(username), LOCK_TTL);
        }
        if (n != null && n >= MAX_FAILURES) {
            redis.opsForValue().set(lockKey(username), "1", LOCK_TTL);
            redis.delete(failKey(username));
        }
    }

    private static String failKey(String u) { return "iam:login:fail:" + u; }

    private static String lockKey(String u) { return "iam:login:lock:" + u; }
}
