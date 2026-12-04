package com.bankace.iam.auth;

import com.bankace.common.error.BusinessException;
import com.bankace.iam.jwt.IssuedToken;
import com.bankace.iam.jwt.JwtTokenService;
import com.bankace.iam.user.PermissionService;
import com.bankace.iam.user.UserEntity;
import com.bankace.iam.user.UserRepository;
import java.time.Duration;
import java.time.Instant;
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
    private final String dummyHash;

    public AuthService(UserRepository users, LoginLogRepository logs, PasswordEncoder encoder,
            PermissionService permissions, JwtTokenService tokens, RefreshTokenStore refreshStore,
            LoginAttemptGuard attempts) {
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
}
