package com.bankace.iam.user;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** 开发/演示：配置了 bankace.iam.initial-password 时，为尚无密码哈希的用户设置初始密码。 */
@Component
public class DevPasswordInitializer implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DevPasswordInitializer.class);

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final String initialPassword;

    public DevPasswordInitializer(UserRepository users, PasswordEncoder encoder,
            @Value("${bankace.iam.initial-password:}") String initialPassword) {
        this.users = users;
        this.encoder = encoder;
        this.initialPassword = initialPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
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
