package com.bankace.iam.infra.redis;

import com.bankace.iam.application.port.RefreshTokenStore;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** Redis：iam:refresh:{token} -> userId，TTL 8h。 */
@Component
public class RedisRefreshTokenStore implements RefreshTokenStore {
    public static final Duration TTL = Duration.ofHours(8);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final StringRedisTemplate redis;

    public RedisRefreshTokenStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public String issue(String userId) {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(b);
        redis.opsForValue().set(key(token), userId, TTL);
        return token;
    }

    /** 原子消费（GETDEL）。 */
    @Override
    public Optional<String> consume(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(redis.opsForValue().getAndDelete(key(token)));
    }

    @Override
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
