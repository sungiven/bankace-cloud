package com.bankace.gateway;

import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import java.time.Duration;
import java.util.Objects;
import org.springframework.cloud.circuitbreaker.resilience4j.ReactiveResilience4JCircuitBreakerFactory;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JConfigBuilder;
import org.springframework.cloud.client.circuitbreaker.Customizer;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import reactor.core.publisher.Mono;

@Configuration(proxyBeanMethods = false)
public class GatewayConfig {

    /**
     * 限流 key = 直连对端地址。<b>不信任 X-Forwarded-For</b>：该头可被客户端任意伪造，
     * 信任它会让攻击者每次换一个值即可绕过登录限流。若网关前部署了可信反向代理/LB，
     * 应改为在代理处覆盖该头并由此处按可信跳数解析，而非直接取头。
     */
    @Bean
    public KeyResolver clientIpKeyResolver() {
        return exchange -> {
            var addr = exchange.getRequest().getRemoteAddress();
            if (addr == null || addr.getAddress() == null) {
                return Mono.just("unknown");
            }
            return Mono.just(addr.getAddress().getHostAddress());
        };
    }

    /** 与 servlet 服务同契约：RS256 + 默认校验(exp/nbf) + issuer + 必须有 jti 与 exp。 */
    @Bean
    public ReactiveJwtDecoder reactiveJwtDecoder(
            @org.springframework.beans.factory.annotation.Value("${bankace.security.jwk-set-uri}") String jwkSetUri,
            @org.springframework.beans.factory.annotation.Value("${bankace.security.issuer:bankace-iam}") String issuer) {
        NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder.withJwkSetUri(jwkSetUri)
                .jwsAlgorithm(SignatureAlgorithm.RS256).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuer),
                new JwtClaimValidator<Object>("exp", Objects::nonNull),
                new JwtClaimValidator<Object>("jti", Objects::nonNull)));
        return decoder;
    }

    /** 所有熔断器统一 5s TimeLimiter。 */
    @Bean
    public Customizer<ReactiveResilience4JCircuitBreakerFactory> circuitBreakerCustomizer() {
        return factory -> factory.configureDefault(id -> new Resilience4JConfigBuilder(id)
                .timeLimiterConfig(TimeLimiterConfig.custom().timeoutDuration(Duration.ofSeconds(5)).build())
                .build());
    }
}
