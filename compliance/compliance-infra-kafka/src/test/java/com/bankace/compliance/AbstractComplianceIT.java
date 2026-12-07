package com.bankace.compliance;

import com.bankace.common.testsupport.TestJwtSupport;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
public abstract class AbstractComplianceIT {
    public static final String SOURCE_TOPIC = "bankace.treasury.deal.v1";
    public static final String DLT_TOPIC = "bankace.treasury.deal.v1.compliance-monitor.DLT";

    protected static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16");
    protected static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7").withExposedPorts(6379);
    protected static final KafkaContainer KAFKA = new KafkaContainer(DockerImageName.parse("apache/kafka:4.0.0"));
    protected static final TestJwtSupport JWT;

    static {
        PG.start();
        REDIS.start();
        KAFKA.start();
        JWT = TestJwtSupport.start();
        // 与 infra 一致：显式建主题（不依赖 broker 自动建），源主题与死信主题均 3 分区
        Properties p = new Properties();
        p.put(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        try (AdminClient admin = AdminClient.create(p)) {
            admin.createTopics(List.of(new NewTopic(SOURCE_TOPIC, 3, (short) 1),
                    new NewTopic(DLT_TOPIC, 3, (short) 1))).all().get();
        } catch (Exception e) {
            throw new IllegalStateException("创建测试主题失败", e);
        }
    }

    @Autowired
    protected KafkaTemplate<String, String> kafka;

    protected static String tokenFor(String username, List<String> roles, Map<String, String> perms) {
        return JWT.token("U-" + username, username, roles, perms);
    }

    protected void sendEnvelope(String key, String json) {
        try {
            kafka.send(SOURCE_TOPIC, key, json).get();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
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
    }
}
