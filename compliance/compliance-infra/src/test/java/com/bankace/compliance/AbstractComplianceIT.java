package com.bankace.compliance;

import com.bankace.common.testsupport.TestJwtSupport;
import java.util.List;
import java.util.Map;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * compliance-infra 集成测试基类：只起 PostgreSQL + Redis + 测试 JWKS，不起 Kafka（本模块类路径上也没有 spring-kafka，
 * 消费侧关闭 {@code bankace.consumer.enabled=false}）。需要成交事件的用例直接调用 {@code IngestDealUseCase}；
 * 经 Kafka 端到端的监控测试在 compliance-infra-kafka。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "bankace.consumer.enabled=false")
@ActiveProfiles("test")
public abstract class AbstractComplianceIT {
    protected static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16");
    protected static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7").withExposedPorts(6379);
    protected static final TestJwtSupport JWT;

    static {
        PG.start();
        REDIS.start();
        JWT = TestJwtSupport.start();
    }

    protected static String tokenFor(String username, List<String> roles, Map<String, String> perms) {
        return JWT.token("U-" + username, username, roles, perms);
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", PG::getJdbcUrl);
        r.add("spring.datasource.username", PG::getUsername);
        r.add("spring.datasource.password", PG::getPassword);
        r.add("spring.data.redis.host", REDIS::getHost);
        r.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        r.add("bankace.security.jwk-set-uri", JWT::jwksUri);
    }
}
