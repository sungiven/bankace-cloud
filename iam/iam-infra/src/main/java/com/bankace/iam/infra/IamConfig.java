package com.bankace.iam.infra;

import com.bankace.iam.domain.auth.LoginLockoutPolicy;
import com.bankace.iam.infra.jwt.IamJwtProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(IamJwtProperties.class)
public class IamConfig {
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** 登录失败锁定策略：5 次 / 15 分钟窗口，锁定 15 分钟（应用层判定与 Redis 计数共用同一实例）。 */
    @Bean
    LoginLockoutPolicy loginLockoutPolicy() {
        return LoginLockoutPolicy.DEFAULT;
    }
}
