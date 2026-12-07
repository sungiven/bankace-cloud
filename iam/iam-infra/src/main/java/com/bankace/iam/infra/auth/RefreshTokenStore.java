package com.bankace.iam.infra.auth;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** Redis：iam:refresh:{token} -> userId，TTL 8h。 */
@Component
public class RefreshTokenStore {
    public static final Duration TTL = Duration.ofHours(8);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final StringRedisTemplate redis;

    public RefreshTokenStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public String issue(String userId) {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(b);
        redis.opsForValue().set(key(token), userId, TTL);
        return token;
    }

    /** 原子消费（GETDEL）：旧令牌只能被成功消费一次，返回 userId；不存在/已用返回 null。 */
    public String consume(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        return redis.opsForValue().getAndDelete(key(token));
    }

    /** 登出：仅当令牌属于该用户时才删除，防止删除他人令牌。 */
    public void revokeIfOwnedBy(String token, String userId) {
        if (token == null || token.isBlank()) {
            return;
        }
        if (userId.equals(redis.opsForValue().get(key(token)))) {
            redis.delete(key(token));
        }
    }

    private static String key(String token) {
        return "iam:refresh:" + token;
    }
}
