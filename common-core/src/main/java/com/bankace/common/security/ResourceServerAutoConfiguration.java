package com.bankace.common.security;

import com.bankace.common.error.ApiError;
import com.bankace.common.error.CommonErrorCode;
import com.bankace.common.error.ErrorCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Objects;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Servlet 资源服务器自动配置：无状态、JWKS 验签、issuer 校验、jti 吊销检查，401/403 输出统一 ApiError。
 * GlobalExceptionHandler 由 CommonWebAutoConfiguration 注册（此处不重复注册）。
 */
@AutoConfiguration(
        afterName = "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration",
        // 必须先于 Boot 默认的 SecurityFilterChain 注册，否则 @ConditionalOnMissingBean 会失效
        beforeName = {
                "org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration",
                "org.springframework.boot.autoconfigure.security.servlet.ServletWebSecurityAutoConfiguration"})
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass({HttpSecurity.class, NimbusJwtDecoder.class})
@EnableConfigurationProperties(BankaceSecurityProperties.class)
public class ResourceServerAutoConfiguration {
    private static final Logger log = LoggerFactory.getLogger(ResourceServerAutoConfiguration.class);

    @Bean
    @ConditionalOnMissingBean(JwtDecoder.class)
    public JwtDecoder jwtDecoder(BankaceSecurityProperties props, ObjectProvider<RevokedTokenChecker> checker) {
        if (props.getJwkSetUri() == null || props.getJwkSetUri().isBlank()) {
            throw new IllegalStateException("缺少配置 bankace.security.jwk-set-uri");
        }
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(props.getJwkSetUri())
                .jwsAlgorithm(SignatureAlgorithm.RS256).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(props.getIssuer()),
                new JwtClaimValidator<Object>("exp", Objects::nonNull),
                new JwtClaimValidator<Object>("jti", Objects::nonNull),
                revocationValidator(resolveRevocationChecker(props, checker.getIfAvailable()))));
        return decoder;
    }

    /**
     * 吊销检查默认必须可用（fail-closed）：没有 RevokedTokenChecker bean（如未配置 Redis）时启动失败，
     * 除非显式配置 bankace.security.revocation.enabled=false —— 此时 WARN 并把所有令牌视为未吊销。
     */
    static RevokedTokenChecker resolveRevocationChecker(BankaceSecurityProperties props, RevokedTokenChecker checker) {
        if (!props.getRevocation().isEnabled()) {
            log.warn("bankace.security.revocation.enabled=false：jti 吊销检查已关闭，已登出/吊销的令牌在过期前仍然有效");
            return null;
        }
        if (checker == null) {
            throw new IllegalStateException("令牌吊销检查已启用但缺少 RevokedTokenChecker bean（通常需要 Redis："
                    + "spring-boot-starter-data-redis + spring.data.redis.*）。若确认不需要吊销检查，"
                    + "请显式配置 bankace.security.revocation.enabled=false");
        }
        return checker;
    }

    /** 吊销检查；检查本身失败（如 Redis 不可用）时 fail-closed，按无效令牌处理。 */
    static OAuth2TokenValidator<Jwt> revocationValidator(RevokedTokenChecker checker) {
        return jwt -> {
            if (checker == null) { // 仅当 bankace.security.revocation.enabled=false
                return OAuth2TokenValidatorResult.success();
            }
            try {
                if (checker.isRevoked(jwt.getId())) {
                    return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "令牌已吊销", null));
                }
            } catch (RuntimeException e) {
                log.error("吊销检查失败，拒绝令牌", e);
                return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "吊销检查不可用", null));
            }
            return OAuth2TokenValidatorResult.success();
        };
    }

    @Bean
    @ConditionalOnMissingBean(SecurityFilterChain.class)
    public SecurityFilterChain bankaceSecurityFilterChain(HttpSecurity http, BankaceSecurityProperties props,
            JwtDecoder decoder, ObjectProvider<ObjectMapper> mapper) throws Exception {
        ObjectMapper om = mapper.getIfAvailable(ObjectMapper::new);
        String[] publicPaths = props.getPublicPaths().toArray(String[]::new);
        http.csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a.requestMatchers(publicPaths).permitAll().anyRequest().authenticated())
                .oauth2ResourceServer(o -> o.jwt(j -> j.decoder(decoder))
                        .authenticationEntryPoint((req, res, ex) ->
                                write(om, req, res, CommonErrorCode.UNAUTHENTICATED, "未登录或令牌无效"))
                        .accessDeniedHandler((req, res, ex) ->
                                write(om, req, res, CommonErrorCode.FORBIDDEN, "无权限")))
                .exceptionHandling(Customizer.withDefaults());
        return http.build();
    }

    private static void write(ObjectMapper om, HttpServletRequest req, HttpServletResponse res, ErrorCode code,
            String message) throws IOException {
        res.setStatus(code.status().value());
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.setCharacterEncoding("UTF-8");
        om.writeValue(res.getOutputStream(), ApiError.of(code, message, null, req.getHeader("X-Request-Id")));
    }

    /** Redis 类型只出现在此嵌套类中：spring-data-redis 为 optional，外层类不得引用，否则无 Redis 的服务内省时 NoClassDefFoundError。 */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.data.redis.core.StringRedisTemplate")
    static class RedisRevocationConfiguration {
        @Bean
        @ConditionalOnBean(StringRedisTemplate.class)
        @ConditionalOnMissingBean(RevokedTokenChecker.class)
        RedisRevokedTokenChecker redisRevokedTokenChecker(StringRedisTemplate redis) {
            return new RedisRevokedTokenChecker(redis);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(Aspect.class)
    static class PermissionAspectConfiguration {
        @Bean
        @ConditionalOnMissingBean
        PermissionAspect permissionAspect() {
            return new PermissionAspect();
        }
    }
}
