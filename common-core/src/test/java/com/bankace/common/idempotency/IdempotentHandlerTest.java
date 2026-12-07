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
        properties = {"spring.flyway.enabled=false",
                "bankace.flyway.modules[0].name=idem",
                "bankace.flyway.modules[0].schema=idem_a",
                "bankace.flyway.modules[0].locations=classpath:db/common/processed",
                "bankace.flyway.modules[1].name=idem-b",
                "bankace.flyway.modules[1].schema=idem_b",
                "bankace.flyway.modules[1].locations=classpath:db/common/processed",
                "bankace.idempotency.schemas.c1=idem_a",
                "bankace.idempotency.schemas.c2=idem_b",
                "bankace.idempotency.schemas.c3=idem_a",
                "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration"})
class IdempotentHandlerTest {

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class App {}  // IdempotentHandler 由 common-core 的 IdempotencyAutoConfiguration 注册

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
        // 去重记录写入各消费者所配置的 schema
        assertThat(jdbc.queryForObject("select count(*) from idem_a.processed_event where consumer = 'c1' and event_id = ?",
                Long.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from idem_b.processed_event where consumer = 'c2' and event_id = ?",
                Long.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from idem_a.processed_event where consumer = 'c2'",
                Long.class)).isZero();
    }

    @Test
    void unconfiguredConsumerIsRejected() {
        TransactionTemplate tx = new TransactionTemplate(txm);
        AtomicInteger runs = new AtomicInteger();
        assertThatThrownBy(() -> tx.execute(s -> handler.handleOnce("unknown", UUID.randomUUID(), runs::incrementAndGet)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("unknown");
        assertThat(runs).hasValue(0);
    }

    @Test
    void invalidSchemaNameIsRejected() {
        assertThatThrownBy(() -> new IdempotentHandler(jdbc, java.util.Map.of("c", "Bad;drop")))
                .isInstanceOf(IllegalArgumentException.class);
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
