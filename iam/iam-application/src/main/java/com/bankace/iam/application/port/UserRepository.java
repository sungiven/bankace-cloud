package com.bankace.iam.application.port;

import com.bankace.iam.domain.user.User;
import java.time.Instant;
import java.util.Optional;

/** 出站端口：用户仓储（含角色）。 */
public interface UserRepository {
    Optional<User> findByUsername(String username);

    Optional<User> findById(String id);

    /** 记录最近登录时间。 */
    void recordLogin(String userId, Instant at);
}
