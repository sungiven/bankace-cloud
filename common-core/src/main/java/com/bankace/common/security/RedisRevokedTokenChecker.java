package com.bankace.common.security;

import org.springframework.data.redis.core.StringRedisTemplate;

/** 以 Redis key {@code iam:revoked:<jti>} 是否存在判断令牌是否已吊销。 */
public class RedisRevokedTokenChecker implements RevokedTokenChecker {
    private final StringRedisTemplate redis;

    public RedisRevokedTokenChecker(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public boolean isRevoked(String jti) {
        return Boolean.TRUE.equals(redis.hasKey(RevocationKeys.revokedJti(jti)));
    }
}
