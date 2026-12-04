package com.bankace.gateway;

import com.bankace.common.security.BankaceSecurityProperties;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsConfigurationSource;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.SecurityWebFiltersOrder;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.web.server.SecurityWebFilterChain;

@Configuration(proxyBeanMethods = false)
@EnableWebFluxSecurity
@EnableConfigurationProperties(BankaceSecurityProperties.class)
public class GatewaySecurityConfig {

    @Bean
    public SecurityWebFilterChain gatewaySecurityChain(ServerHttpSecurity http, BankaceSecurityProperties props,
            ReactiveJwtDecoder decoder, ReactiveStringRedisTemplate redis,
            @Value("${bankace.gateway.cors.allowed-origins:}") List<String> allowedOrigins) {
        String[] publicPaths = props.getPublicPaths().toArray(String[]::new);
        return http
                .cors(c -> c.configurationSource(corsSource(allowedOrigins)))
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .authorizeExchange(a -> a.pathMatchers(publicPaths).permitAll().anyExchange().authenticated())
                .oauth2ResourceServer(o -> o.jwt(j -> j.jwtDecoder(decoder))
                        .authenticationEntryPoint((ex, e) ->
                                GatewayErrors.write(ex, HttpStatus.UNAUTHORIZED, GatewayErrors.UNAUTHENTICATED, "未登录或令牌无效"))
                        .accessDeniedHandler((ex, e) ->
                                GatewayErrors.write(ex, HttpStatus.FORBIDDEN, GatewayErrors.FORBIDDEN, "无权限")))
                .addFilterAfter(new RevokedJtiWebFilter(redis), SecurityWebFiltersOrder.AUTHENTICATION)
                .build();
    }

    /** CORS 预留：仅放行 bankace.gateway.cors.allowed-origins 中的来源；默认空 = 不放行任何跨域。 */
    static CorsConfigurationSource corsSource(List<String> allowedOrigins) {
        UrlBasedCorsConfigurationSource src = new UrlBasedCorsConfigurationSource();
        List<String> origins = allowedOrigins.stream().filter(o -> !o.isBlank()).toList();
        if (!origins.isEmpty()) {
            CorsConfiguration c = new CorsConfiguration();
            c.setAllowedOrigins(origins);
            c.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
            c.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Request-Id"));
            c.setExposedHeaders(List.of("X-Request-Id"));
            c.setMaxAge(3600L);
            src.registerCorsConfiguration("/**", c);
        }
        return src;
    }
}
