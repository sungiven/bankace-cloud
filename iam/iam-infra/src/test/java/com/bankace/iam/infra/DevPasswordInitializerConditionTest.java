package com.bankace.iam.infra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.bankace.iam.infra.persistence.UserJpaRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.crypto.password.PasswordEncoder;

class DevPasswordInitializerConditionTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(UserJpaRepository.class, () -> mock(UserJpaRepository.class))
            .withBean(PasswordEncoder.class, () -> mock(PasswordEncoder.class))
            .withUserConfiguration(DevPasswordInitializer.class);

    @Test void absentByDefault() {
        runner.withPropertyValues("bankace.iam.initial-password=x")
                .run(ctx -> assertThat(ctx).doesNotHaveBean(DevPasswordInitializer.class));
    }

    @Test void absentWhenExplicitlyDisabled() {
        runner.withPropertyValues("bankace.iam.dev-password-init.enabled=false")
                .run(ctx -> assertThat(ctx).doesNotHaveBean(DevPasswordInitializer.class));
    }

    @Test void presentWhenEnabled() {
        runner.withPropertyValues("bankace.iam.dev-password-init.enabled=true")
                .run(ctx -> assertThat(ctx).hasSingleBean(DevPasswordInitializer.class));
    }
}
