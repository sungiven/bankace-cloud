package com.bankace.common.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.ConnectException;
import java.sql.SQLTransientConnectionException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.transaction.CannotCreateTransactionException;

class InfraFailuresTest {

    @Test
    void recognisesInfraExceptionsDirectlyAndBySubclass() {
        assertThat(InfraFailures.isInfra(new CannotCreateTransactionException("tx"))).isTrue();
        assertThat(InfraFailures.isInfra(new DataAccessResourceFailureException("db down"))).isTrue();
        assertThat(InfraFailures.isInfra(new CannotGetJdbcConnectionException("no conn"))).isTrue();
        assertThat(InfraFailures.isInfra(new RecoverableDataAccessException("rec"))).isTrue();
        // QueryTimeoutException 继承 TransientDataAccessException
        assertThat(InfraFailures.isInfra(new QueryTimeoutException("timeout"))).isTrue();
        assertThat(InfraFailures.isInfra(new ConnectException("refused"))).isTrue();
        // SQLTransientConnectionException 继承 SQLTransientException
        assertThat(InfraFailures.isInfra(new SQLTransientConnectionException("x"))).isTrue();
    }

    @Test
    void walksCauseChain() {
        Exception wrapped = new RuntimeException("listener failed",
                new IllegalStateException("outer", new CannotCreateTransactionException("tx",
                        new ConnectException("refused"))));
        assertThat(InfraFailures.isInfra(wrapped)).isTrue();
    }

    @Test
    void businessAndDataExceptionsAreNotInfra() {
        assertThat(InfraFailures.isInfra(new RuntimeException("boom"))).isFalse();
        assertThat(InfraFailures.isInfra(new InvalidEventException("bad"))).isFalse();
        assertThat(InfraFailures.isInfra(new DataIntegrityViolationException("dup"))).isFalse();
        assertThat(InfraFailures.isInfra(new RuntimeException("x",
                new IllegalArgumentException("bad")))).isFalse();
        assertThat(InfraFailures.isInfra(null)).isFalse();
    }

    @Test
    void selfReferencingCauseDoesNotLoop() {
        RuntimeException a = new RuntimeException("a");
        RuntimeException b = new RuntimeException("b", a);
        a.initCause(b);
        assertThat(InfraFailures.isInfra(b)).isFalse();
    }
}
