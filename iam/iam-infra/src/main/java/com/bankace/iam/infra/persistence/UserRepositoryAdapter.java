package com.bankace.iam.infra.persistence;

import com.bankace.iam.application.port.UserRepository;
import com.bankace.iam.domain.user.User;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** 用户仓储适配器：iam_user（JPA）+ iam_user_role（角色，按编码升序）→ 领域 {@link User}。 */
@Repository
public class UserRepositoryAdapter implements UserRepository {
    private final UserJpaRepository jpa;
    private final JdbcTemplate jdbc;

    public UserRepositoryAdapter(UserJpaRepository jpa, JdbcTemplate jdbc) {
        this.jpa = jpa;
        this.jdbc = jdbc;
    }

    @Override
    public Optional<User> findByUsername(String username) {
        return jpa.findByUsername(username).map(this::toDomain);
    }

    @Override
    public Optional<User> findById(String id) {
        return jpa.findById(id).map(this::toDomain);
    }

    @Override
    @Transactional
    public void recordLogin(String userId, Instant at) {
        jpa.findById(userId).ifPresent(e -> e.setLastLoginAt(at));
    }

    private User toDomain(UserJpaEntity e) {
        List<String> roles = jdbc.queryForList(
                "SELECT role_code FROM iam.iam_user_role WHERE user_id = ? ORDER BY role_code", String.class, e.getId());
        return new User(e.getId(), e.getUsername(), e.getName(), roles, e.isActive(), e.getPasswordHash());
    }
}
