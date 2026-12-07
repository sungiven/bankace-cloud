package com.bankace.iam.infra.redis;

import com.bankace.common.security.RevocationKeys;
import com.bankace.iam.application.port.RevocationRegistry;
import java.time.Duration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** Redis：iam:revoked:{jti} = "1"（与资源服务器的吊销检查共用 {@link RevocationKeys}）。 */
@Component
public class RedisRevocationRegistry implements RevocationRegistry {
    private final StringRedisTemplate redis;

    public RedisRevocationRegistry(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public void revoke(String jti, Duration ttl) {
        redis.opsForValue().set(RevocationKeys.revokedJti(jti), "1", ttl);
    }
}
