package com.bankace.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

@ExtendWith(OutputCaptureExtension.class)
class ResourceServerWithoutRedisTest {
    @org.springframework.context.annotation.Configuration
    @org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
    @org.springframework.web.servlet.config.annotation.EnableWebMvc
    static class Web {}

    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withClassLoader(new FilteredClassLoader(StringRedisTemplate.class))
            .withConfiguration(AutoConfigurations.of(SecurityAutoConfiguration.class,
                    ResourceServerAutoConfiguration.class))
            .withUserConfiguration(Web.class)
            .withPropertyValues("bankace.security.jwk-set-uri=http://localhost:1/jwks");

    @Test void startupFailsWithoutRevocationCheckerByDefault() {
        runner.run(ctx -> {
            assertThat(ctx).hasFailed();
            assertThat(ctx.getStartupFailure()).rootCause()
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("RevokedTokenChecker")
                    .hasMessageContaining("bankace.security.revocation.enabled=false");
        });
    }

    @Test void startupFailsWhenRevocationExplicitlyEnabledWithoutChecker() {
        runner.withPropertyValues("bankace.security.revocation.enabled=true")
                .run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test void contextStartsWithoutRedisWhenRevocationExplicitlyDisabled(CapturedOutput out) {
        runner.withPropertyValues("bankace.security.revocation.enabled=false").run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx).hasSingleBean(JwtDecoder.class);
            assertThat(ctx).hasSingleBean(SecurityFilterChain.class);
            assertThat(ctx).doesNotHaveBean(RevokedTokenChecker.class);
        });
        assertThat(out.getOut()).contains("WARN").contains("bankace.security.revocation.enabled=false");
    }

    @Test void disabledRevocationTreatsTokensAsNotRevoked() {
        BankaceSecurityProperties props = new BankaceSecurityProperties();
        props.getRevocation().setEnabled(false);
        RevokedTokenChecker alwaysRevoked = jti -> true;
        assertThat(ResourceServerAutoConfiguration.resolveRevocationChecker(props, alwaysRevoked)).isNull();
        assertThat(ResourceServerAutoConfiguration.revocationValidator(null).validate(null).hasErrors()).isFalse();
    }
}
