package com.bankace.common.consumer;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.kafka.listener.ListenerExecutionFailedException;
import org.springframework.util.backoff.BackOff;
import org.springframework.util.backoff.BackOffExecution;

class InfraBackOffTest {

    @Test
    void backOffFunctionReturnsUnboundedBackOffOnlyForInfra() {
        var fn = InfraBackOff.backOffFunction(100, 2.0, 60_000);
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
