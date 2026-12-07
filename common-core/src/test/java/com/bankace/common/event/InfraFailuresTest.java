package com.bankace.common.consumer;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.ConnectException;
import java.sql.SQLTransientConnectionException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.kafka.listener.ListenerExecutionFailedException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.util.backoff.BackOff;
import org.springframework.util.backoff.BackOffExecution;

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
        Exception wrapped = new ListenerExecutionFailedException("listener failed",
                new IllegalStateException("outer", new CannotCreateTransactionException("tx",
                        new ConnectException("refused"))));
        assertThat(InfraFailures.isInfra(wrapped)).isTrue();
    }

    @Test
    void businessAndDataExceptionsAreNotInfra() {
        assertThat(InfraFailures.isInfra(new RuntimeException("boom"))).isFalse();
        assertThat(InfraFailures.isInfra(new InvalidEventException("bad"))).isFalse();
        assertThat(InfraFailures.isInfra(new DataIntegrityViolationException("dup"))).isFalse();
        assertThat(InfraFailures.isInfra(new ListenerExecutionFailedException("x",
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

    @Test
    void backOffFunctionReturnsUnboundedBackOffOnlyForInfra() {
        var fn = InfraFailures.backOffFunction(100, 2.0, 60_000);
        ConsumerRecord<String, String> rec = new ConsumerRecord<>("t", 0, 0L, "k", "v");
        assertThat(fn.apply(rec, new RuntimeException("biz"))).isNull();

        BackOff backOff = fn.apply(rec, new ListenerExecutionFailedException("x",
                new DataAccessResourceFailureException("db down")));
        assertThat(backOff).isNotNull();
        BackOffExecution exec = backOff.start();
        long total = 0;
        long max = 0;
        for (int i = 0; i < 10_000; i++) { // 远超任何有界预算：永不返回 STOP
            long next = exec.nextBackOff();
            assertThat(next).isNotEqualTo(BackOffExecution.STOP);
            total += next;
            max = Math.max(max, next);
        }
        assertThat(max).isEqualTo(60_000); // 单次封顶 60s（< max.poll.interval.ms 默认 300s）
        assertThat(total).isGreaterThan(24L * 3600 * 1000); // 累计时长不受 maxElapsed 限制
    }
}
