package com.bankace.iam.infra;

import com.bankace.iam.infra.persistence.UserJpaRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 仅开发/演示：显式开启 bankace.iam.dev-password-init.enabled=true（默认关闭）且配置了
 * bankace.iam.initial-password 时，为尚无密码哈希的用户设置初始密码。生产环境不得开启。
 */
@Component
@ConditionalOnProperty(name = "bankace.iam.dev-password-init.enabled", havingValue = "true")
public class DevPasswordInitializer implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DevPasswordInitializer.class);

    private final UserJpaRepository users;
    private final PasswordEncoder encoder;
    private final String initialPassword;

    public DevPasswordInitializer(UserJpaRepository users, PasswordEncoder encoder,
            @Value("${bankace.iam.initial-password:}") String initialPassword) {
        this.users = users;
        this.encoder = encoder;
        this.initialPassword = initialPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        log.warn("开发用初始密码初始化已开启（bankace.iam.dev-password-init.enabled=true），仅限开发/演示环境，生产须关闭");
        if (initialPassword == null || initialPassword.isBlank()) {
            return;
        }
        var pending = users.findByPasswordHashIsNull();
        if (pending.isEmpty()) {
            return;
        }
        String hash = encoder.encode(initialPassword);
        pending.forEach(u -> u.setPasswordHash(hash));
        users.saveAll(pending);
        log.info("已为 {} 个用户设置初始密码", pending.size());
    }
}
