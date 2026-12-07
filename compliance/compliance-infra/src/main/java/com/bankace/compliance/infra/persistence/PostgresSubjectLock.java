package com.bankace.compliance.infra.persistence;

import com.bankace.compliance.application.port.SubjectLock;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 主体锁：PostgreSQL 事务级 advisory 锁 {@code pg_advisory_xact_lock(0x434D5031, hashtext(subject))}。 */
@Component
class PostgresSubjectLock implements SubjectLock {
    /** advisory 锁命名空间（两参数形式的第一个 key）：合规监控主体串行。0x434D5031 = "CMP1"。 */
    static final int SUBJECT_LOCK_NAMESPACE = 0x434D5031;

    private final JdbcTemplate jdbc;

    PostgresSubjectLock(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void lock(String subjectCode) {
        jdbc.query("SELECT pg_advisory_xact_lock(?, hashtext(CAST(? AS text)))", rs -> null,
                SUBJECT_LOCK_NAMESPACE, subjectCode);
    }
}
