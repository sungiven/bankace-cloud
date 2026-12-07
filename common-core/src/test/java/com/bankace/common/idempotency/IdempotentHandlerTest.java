package com.bankace.common.idempotency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;

@SpringBootTest(classes = IdempotentHandlerTest.App.class, webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"spring.flyway.locations=classpath:db/common",
                "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration"})
class IdempotentHandlerTest {

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class App {
        @org.springframework.context.annotation.Bean
        IdempotentHandler idempotentHandler(JdbcTemplate jdbc) {
            return new IdempotentHandler(jdbc);
        }
    }

    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16");

    static {
        PG.start();
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", PG::getJdbcUrl);
        r.add("spring.datasource.username", PG::getUsername);
        r.add("spring.datasource.password", PG::getPassword);
    }

    @Autowired IdempotentHandler handler;
    @Autowired PlatformTransactionManager txm;
    @Autowired JdbcTemplate jdbc;

    @Test
    void handleOnceSkipsDuplicateEvent() {
        UUID id = UUID.randomUUID();
        AtomicInteger runs = new AtomicInteger();
        TransactionTemplate tx = new TransactionTemplate(txm);

        Boolean first = tx.execute(s -> handler.handleOnce("c1", id, runs::incrementAndGet));
        Boolean second = tx.execute(s -> handler.handleOnce("c1", id, runs::incrementAndGet));

        assertThat(first).isTrue();
        assertThat(second).isFalse();
        assertThat(runs).hasValue(1);
        // 不同 consumer 互不影响
        assertThat(Boolean.TRUE.equals(tx.execute(s -> handler.handleOnce("c2", id, runs::incrementAndGet)))).isTrue();
    }

    @Test
    void handleOnceRequiresTransaction() {
        assertThatThrownBy(() -> handler.handleOnce("c1", UUID.randomUUID(), () -> {}))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void failedActionRollsBackDedupRecord() {
        UUID id = UUID.randomUUID();
        TransactionTemplate tx = new TransactionTemplate(txm);
        assertThatThrownBy(() -> tx.execute(s -> handler.handleOnce("c3", id, () -> {
            throw new IllegalStateException("boom");
        }))).isInstanceOf(IllegalStateException.class);
        assertThat(Boolean.TRUE.equals(tx.execute(s -> handler.handleOnce("c3", id, () -> {})))).isTrue();
    }
}
