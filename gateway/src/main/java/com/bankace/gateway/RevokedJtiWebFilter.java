package com.bankace.gateway;

import com.bankace.common.security.RevocationKeys;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * 认证之后检查 jti 是否已吊销。Redis 不可用时 fail-closed（401）。
 * 刻意不注册为 Spring Bean：仅由安全链在 AUTHENTICATION 之后挂载，避免被全局 WebFilter 链重复/提前执行。
 */
public class RevokedJtiWebFilter implements WebFilter {
    private static final Logger log = LoggerFactory.getLogger(RevokedJtiWebFilter.class);

    private final ReactiveStringRedisTemplate redis;

    public RevokedJtiWebFilter(ReactiveStringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        return ReactiveSecurityContextHolder.getContext()
                .map(ctx -> ctx.getAuthentication())
                .filter(a -> a instanceof JwtAuthenticationToken)
                .cast(JwtAuthenticationToken.class)
                .flatMap(a -> {
                    String jti = a.getToken().getId();
                    if (jti == null) {
                        return Mono.just(true);
                    }
                    return redis.hasKey(RevocationKeys.revokedJti(jti))
                            .timeout(Duration.ofMillis(500))
                            .onErrorResume(e -> {
                                log.error("吊销检查失败，拒绝令牌", e);
                                return Mono.just(true);
                            });
                })
                .defaultIfEmpty(false)
                .flatMap(revoked -> revoked
                        ? GatewayErrors.write(exchange, HttpStatus.UNAUTHORIZED, GatewayErrors.UNAUTHENTICATED, "令牌已吊销或无效")
                        : chain.filter(exchange));
    }
}
