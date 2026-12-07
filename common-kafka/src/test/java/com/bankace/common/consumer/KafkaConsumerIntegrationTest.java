package com.bankace.common.consumer;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.common.event.InvalidEventException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.RecordInterceptor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest(classes = KafkaConsumerIntegrationTest.App.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.autoconfigure.exclude="
                        + "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,"
                        + "org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration",
                "spring.kafka.consumer.auto-offset-reset=earliest",
                "bankace.consumer.enabled=true",
                "bankace.consumer.backoff.initial=100ms",
                "bankace.consumer.backoff.multiplier=2.0",
                "bankace.consumer.backoff.max-interval=200ms",
                "bankace.consumer.backoff.max-elapsed=1s",
                "bankace.consumer.infra-backoff.max-interval=200ms"})
class KafkaConsumerIntegrationTest {

    static final String GROUP = "it-consumer";
    static final String T_POISON = "it.poison";
    static final String T_TRANSIENT = "it.transient";
    static final String T_EXHAUSTED = "it.exhausted";
    static final String T_TRACE = "it.trace";
    static final String T_INFRA = "it.infra";
    /** 有界预算（累计 1s、单次 ≤200ms）最多约 6 次投递；基础设施异常连续失败 15 次（约 3s）仍不得进死信。 */
    static final int INFRA_FAILURES = 15;

    static final KafkaContainer KAFKA = new KafkaContainer(DockerImageName.parse("apache/kafka:4.0.0"));

    static {
        KAFKA.start();
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    static final AtomicInteger poisonCalls = new AtomicInteger();
    static final AtomicInteger transientCalls = new AtomicInteger();
    static final AtomicInteger exhaustedCalls = new AtomicInteger();
    static final AtomicInteger infraCalls = new AtomicInteger();
    static final BlockingQueue<String> infraProcessed = new LinkedBlockingQueue<>();
    static final BlockingQueue<String> traceSeen = new LinkedBlockingQueue<>();

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class App {
        @Bean NewTopic poison() { return new NewTopic(T_POISON, 3, (short) 1); }
        @Bean NewTopic transientTopic() { return new NewTopic(T_TRANSIENT, 1, (short) 1); }
        @Bean NewTopic exhausted() { return new NewTopic(T_EXHAUSTED, 1, (short) 1); }
        @Bean NewTopic trace() { return new NewTopic(T_TRACE, 1, (short) 1); }
        @Bean NewTopic infra() { return new NewTopic(T_INFRA, 1, (short) 1); }
        @Bean Listeners listeners() { return new Listeners(); }
    }

    static class Listeners {
        @KafkaListener(topics = T_POISON, groupId = GROUP)
        void poison(String value) {
            poisonCalls.incrementAndGet();
            throw new InvalidEventException("poison: " + value);
        }

        @KafkaListener(topics = T_TRANSIENT, groupId = GROUP)
        void transientFailure(String value) {
            if (transientCalls.incrementAndGet() < 3) {
                throw new RuntimeException("transient");
            }
        }

        @KafkaListener(topics = T_EXHAUSTED, groupId = GROUP)
        void exhausted(String value) {
            exhaustedCalls.incrementAndGet();
            throw new RuntimeException("always");
        }

        @KafkaListener(topics = T_INFRA, groupId = GROUP)
        void infraFailure(String value) {
            if (infraCalls.incrementAndGet() <= INFRA_FAILURES) {
                throw new DataAccessResourceFailureException("db down #" + infraCalls.get());
            }
            infraProcessed.add(value);
        }

        @KafkaListener(topics = T_TRACE, groupId = GROUP)
        void trace(String value) {
            String v = MDC.get("requestId");
            traceSeen.add(v == null ? "<null>" : v);
        }
    }

    @Autowired KafkaTemplate<String, String> kafka;

    private void send(String topic, String value) throws Exception {
        kafka.send(topic, "k-" + UUID.randomUUID(), value).get(10, TimeUnit.SECONDS);
    }

    private List<ConsumerRecord<String, String>> readDlt(String topic, int expected, Duration timeout) {
        Properties p = new Properties();
        p.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        p.put(ConsumerConfig.GROUP_ID_CONFIG, "dlt-reader-" + UUID.randomUUID());
        p.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        p.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        p.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        List<ConsumerRecord<String, String>> out = new ArrayList<>();
        try (KafkaConsumer<String, String> c = new KafkaConsumer<>(p)) {
            c.subscribe(List.of(topic));
            long deadline = System.currentTimeMillis() + timeout.toMillis();
            while (out.size() < expected && System.currentTimeMillis() < deadline) {
                c.poll(Duration.ofMillis(500)).forEach(out::add);
            }
        }
        return out;
    }

    @Test
    void poisonMessageGoesToDltWithoutRetry() throws Exception {
        String value = "{\"poison\":" + UUID.randomUUID() + "}";
        send(T_POISON, value);
        List<ConsumerRecord<String, String>> dlt = readDlt(T_POISON + "." + GROUP + ".DLT", 1, Duration.ofSeconds(30));
        assertThat(dlt).extracting(ConsumerRecord::value).contains(value);
        assertThat(poisonCalls.get()).isEqualTo(1);
    }

    @Test
    void transientFailureIsRetriedThenSucceeds() throws Exception {
        send(T_TRANSIENT, "t-1");
        long deadline = System.currentTimeMillis() + 30_000;
        while (transientCalls.get() < 3 && System.currentTimeMillis() < deadline) {
            Thread.sleep(100);
        }
        assertThat(transientCalls.get()).isEqualTo(3);
        Thread.sleep(1500); // 若错误地继续重试/投死信，给它时间暴露
        assertThat(transientCalls.get()).isEqualTo(3);
        assertThat(readDlt(T_TRANSIENT + "." + GROUP + ".DLT", 1, Duration.ofSeconds(3))).isEmpty();
    }

    @Test
    void exhaustedRetriesGoToDlt() throws Exception {
        send(T_EXHAUSTED, "always-fails");
        List<ConsumerRecord<String, String>> dlt =
                readDlt(T_EXHAUSTED + "." + GROUP + ".DLT", 1, Duration.ofSeconds(30));
        assertThat(dlt).extracting(ConsumerRecord::value).containsExactly("always-fails");
        assertThat(exhaustedCalls.get()).isGreaterThan(1);
    }

    @Test
    void infraFailureRetriesBeyondBoundedBudgetAndNeverGoesToDlt() throws Exception {
        send(T_INFRA, "infra-1");
        assertThat(infraProcessed.poll(60, TimeUnit.SECONDS)).isEqualTo("infra-1");
        assertThat(infraCalls.get()).isEqualTo(INFRA_FAILURES + 1);
        assertThat(readDlt(T_INFRA + "." + GROUP + ".DLT", 1, Duration.ofSeconds(3))).isEmpty();
    }

    @Test
    void traceIdHeaderIsVisibleInMdcDuringListener() throws Exception {
        ProducerRecord<String, String> rec = new ProducerRecord<>(T_TRACE, "k", "with-trace");
        rec.headers().add("traceId", "t-123".getBytes(StandardCharsets.UTF_8));
        kafka.send(rec).get(10, TimeUnit.SECONDS);
        assertThat(traceSeen.poll(30, TimeUnit.SECONDS)).isEqualTo("t-123");

        // 同一监听线程（单分区、并发 1）上的下一条无 traceId 消息：MDC 已被清理，不残留上一条的值
        send(T_TRACE, "without-trace");
        assertThat(traceSeen.poll(30, TimeUnit.SECONDS)).isEqualTo("<null>");
    }

    @Test
    void interceptorRestoresPreviousMdcValue() {
        TraceIdRecordInterceptor interceptor = new TraceIdRecordInterceptor();
        ConsumerRecord<Object, Object> rec = new ConsumerRecord<>("t", 0, 0L, "k", "v");
        rec.headers().add("traceId", "t-456".getBytes(StandardCharsets.UTF_8));
        MDC.put("requestId", "outer");
        try {
            interceptor.intercept(rec, null);
            assertThat(MDC.get("requestId")).isEqualTo("t-456");
            interceptor.failure(rec, new RuntimeException("x"), null);
            // failure 之后错误处理器（重试/死信）仍在本线程运行，traceId 需保留到 afterRecord
            assertThat(MDC.get("requestId")).isEqualTo("t-456");
            interceptor.afterRecord(rec, null);
            assertThat(MDC.get("requestId")).isEqualTo("outer");
        } finally {
            MDC.remove("requestId");
        }
    }

    @Test
    void disabledByDefault() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(KafkaAutoConfiguration.class,
                        KafkaConsumerAutoConfiguration.class))
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    assertThat(ctx).doesNotHaveBean(CommonErrorHandler.class);
                    assertThat(ctx).doesNotHaveBean(RecordInterceptor.class);
                });
        new ApplicationContextRunner()
                .withPropertyValues("bankace.consumer.enabled=true")
                .withConfiguration(AutoConfigurations.of(KafkaAutoConfiguration.class,
                        KafkaConsumerAutoConfiguration.class))
                .run(ctx -> {
                    assertThat(ctx).hasSingleBean(DefaultErrorHandler.class);
                    assertThat(ctx).hasSingleBean(TraceIdRecordInterceptor.class);
                });
    }
}
