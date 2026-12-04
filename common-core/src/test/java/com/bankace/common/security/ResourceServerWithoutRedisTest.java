package com.bankace.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

class ResourceServerWithoutRedisTest {
    @org.springframework.context.annotation.Configuration
    @org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
    @org.springframework.web.servlet.config.annotation.EnableWebMvc
    static class Web {}

    @Test void contextStartsWithoutRedisOnClasspath() {
        new WebApplicationContextRunner()
                .withClassLoader(new FilteredClassLoader(StringRedisTemplate.class))
                .withConfiguration(AutoConfigurations.of(SecurityAutoConfiguration.class,
                        ResourceServerAutoConfiguration.class))
                .withUserConfiguration(Web.class)
                .withPropertyValues("bankace.security.jwk-set-uri=http://localhost:1/jwks")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    assertThat(ctx).hasSingleBean(JwtDecoder.class);
                    assertThat(ctx).hasSingleBean(SecurityFilterChain.class);
                    assertThat(ctx).doesNotHaveBean(RevokedTokenChecker.class);
                });
    }
}
