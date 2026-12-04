package com.bankace.gateway;

import com.bankace.common.security.BankaceSecurityProperties;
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
            ReactiveJwtDecoder decoder, ReactiveStringRedisTemplate redis) {
        String[] publicPaths = props.getPublicPaths().toArray(String[]::new);
        return http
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
}
