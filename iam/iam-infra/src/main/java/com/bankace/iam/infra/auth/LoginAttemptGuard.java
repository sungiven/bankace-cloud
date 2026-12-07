package com.bankace.iam.infra.auth;

import java.time.Duration;
import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/**
 * 登录失败锁定：在校验密码之前原子地预占一次尝试（INCR + 首次设置 15 分钟 TTL），
 * 计数超过 5 即锁定，无需再校验密码。登录成功则清零。避免“先检查后计数”被并发绕过。
 * 计数到达 5（触发锁定的那次失败）时把 TTL 重置为完整的 15 分钟，保证锁定期总是从锁定时刻起满 15 分钟，
 * 而不是首次失败窗口的剩余时间；锁定期间的后续尝试不再延长。
 */
@Component
public class LoginAttemptGuard {
    public static final int MAX_ATTEMPTS = 5;
    public static final Duration WINDOW = Duration.ofMinutes(15);
    public static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private static final DefaultRedisScript<Long> INCR_WITH_TTL = new DefaultRedisScript<>(
            "local n = redis.call('INCR', KEYS[1]) "
                    + "if n == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) "
                    + "elseif n == tonumber(ARGV[2]) then redis.call('PEXPIRE', KEYS[1], ARGV[3]) end "
                    + "return n", Long.class);

    private final StringRedisTemplate redis;

    public LoginAttemptGuard(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** 预占一次尝试；返回 true 表示允许继续校验密码，false 表示已锁定。 */
    public boolean tryAcquire(String username) {
        Long n = redis.execute(INCR_WITH_TTL, List.of(key(username)), String.valueOf(WINDOW.toMillis()),
                String.valueOf(MAX_ATTEMPTS), String.valueOf(LOCK_DURATION.toMillis()));
        return n != null && n <= MAX_ATTEMPTS;
    }

    /** 登录成功：清零计数。 */
    public void reset(String username) {
        redis.delete(key(username));
    }

    static String key(String username) {
        return "iam:login-fail:" + username;
    }
}
