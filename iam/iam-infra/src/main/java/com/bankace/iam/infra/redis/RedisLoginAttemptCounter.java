package com.bankace.iam.infra.redis;

import com.bankace.iam.application.port.LoginAttemptCounter;
import com.bankace.iam.domain.auth.LoginLockoutPolicy;
import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/**
 * Redis 登录失败计数：iam:login-fail:{username}。用 Lua 原子执行 INCR + 按 {@link LoginLockoutPolicy#expiryAfter}
 * 设过期（首次 → 窗口；到达上限 → 完整锁定时长；其余保持）。
 */
@Component
public class RedisLoginAttemptCounter implements LoginAttemptCounter {
    private static final DefaultRedisScript<Long> INCR_WITH_TTL = new DefaultRedisScript<>(
            "local n = redis.call('INCR', KEYS[1]) "
                    + "if n == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) "
                    + "elseif n == tonumber(ARGV[2]) then redis.call('PEXPIRE', KEYS[1], ARGV[3]) end "
                    + "return n", Long.class);

    private final StringRedisTemplate redis;
    private final LoginLockoutPolicy policy;

    public RedisLoginAttemptCounter(StringRedisTemplate redis, LoginLockoutPolicy policy) {
        this.redis = redis;
        this.policy = policy;
    }

    /** 返回预占后的计数；脚本无返回时视为已锁定（返回 Long.MAX_VALUE）。 */
    @Override
    public long acquire(String username) {
        Long n = redis.execute(INCR_WITH_TTL, List.of(key(username)), String.valueOf(policy.window().toMillis()),
                String.valueOf(policy.maxAttempts()), String.valueOf(policy.lockDuration().toMillis()));
        return n == null ? Long.MAX_VALUE : n;
    }

    @Override
    public void reset(String username) {
        redis.delete(key(username));
    }

    public static String key(String username) {
        return "iam:login-fail:" + username;
    }
}
