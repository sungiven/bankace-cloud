package com.bankace.treasury;

import com.bankace.common.testsupport.TestJwtSupport;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** treasury-infra-kafka 集成测试基类：PostgreSQL + Redis + Kafka + 测试 JWKS（微服务形态，含 Outbox）。 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
public abstract class AbstractTreasuryKafkaIT {
    protected static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16");
    protected static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7").withExposedPorts(6379);
    protected static final KafkaContainer KAFKA = new KafkaContainer(DockerImageName.parse("apache/kafka:4.0.0"));
    protected static final TestJwtSupport JWT;

    static {
        PG.start();
        REDIS.start();
        KAFKA.start();
        JWT = TestJwtSupport.start();
    }

    protected static String tokenFor(String username, java.util.Map<String, String> perms) {
        return JWT.token("U-" + username, username, java.util.List.of(), perms);
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", PG::getJdbcUrl);
        r.add("spring.datasource.username", PG::getUsername);
        r.add("spring.datasource.password", PG::getPassword);
        r.add("spring.data.redis.host", REDIS::getHost);
        r.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        r.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        r.add("bankace.security.jwk-set-uri", JWT::jwksUri);
        r.add("bankace.business-date", () -> "2026-11-11");
    }
}
