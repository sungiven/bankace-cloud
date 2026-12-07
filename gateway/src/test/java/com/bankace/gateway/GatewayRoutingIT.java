package com.bankace.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.common.security.RevocationKeys;
import com.bankace.common.testsupport.TestJwtSupport;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class GatewayRoutingIT {
    static final TestJwtSupport JWT = TestJwtSupport.start();
    static final MockWebServer IAM = new MockWebServer();
    static final MockWebServer TREASURY = new MockWebServer();
    static final MockWebServer COMPLIANCE = new MockWebServer();
    static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7")).withExposedPorts(6379);

    static {
        Dispatcher ok = new Dispatcher() {
            @Override public MockResponse dispatch(RecordedRequest r) {
                return new MockResponse().setHeader("Content-Type", "application/json").setBody("{\"ok\":true}");
            }
        };
        IAM.setDispatcher(ok);
        TREASURY.setDispatcher(ok);
        COMPLIANCE.setDispatcher(ok);
        try {
            IAM.start();
            TREASURY.start();
            COMPLIANCE.start();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        REDIS.start();
    }

    @AfterAll
    static void stop() throws Exception {
        IAM.shutdown();
        COMPLIANCE.shutdown();
        REDIS.stop();
        JWT.close();
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("bankace.security.jwk-set-uri", JWT::jwksUri);
        r.add("bankace.gateway.iam-uri", () -> "http://localhost:" + IAM.getPort());
        r.add("bankace.gateway.treasury-uri", () -> "http://localhost:" + TREASURY.getPort());
        r.add("bankace.gateway.compliance-uri", () -> "http://localhost:" + COMPLIANCE.getPort());
        r.add("bankace.gateway.cors.allowed-origins", () -> "http://allowed.example");
        r.add("spring.data.redis.host", REDIS::getHost);
        r.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @Autowired WebTestClient web;

    private String token() {
        return JWT.token("u1", "alice", List.of("DEALER"), Map.of("TREASURY", "OPERATE"));
    }

    @Test @Order(1)
    void unauthenticatedRequestIs401() {
        web.get().uri("/api/treasury/deals").exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().exists("X-Request-Id")
                .expectBody().jsonPath("$.code").isEqualTo("GW-4010")
                .jsonPath("$.traceId").value(v -> assertThat(v).isNotNull());
        String rid = web.get().uri("/api/treasury/deals").exchange().returnResult(String.class)
                .getResponseHeaders().getFirst("X-Request-Id");
        web.get().uri("/api/treasury/deals").header("X-Request-Id", rid).exchange()
                .expectBody().jsonPath("$.traceId").isEqualTo(rid);
    }

    @Test
    void invalidClientRequestIdIsRegenerated() {
        web.get().uri("/api/treasury/deals").header("X-Request-Id", "bad id!").exchange()
                .expectHeader().value("X-Request-Id", v -> assertThat(v).isNotEqualTo("bad id!").hasSize(36));
    }

    @Test
    void corsPreflightFromAllowedOriginPasses() {
        web.options().uri("/api/treasury/deals").header("Origin", "http://allowed.example")
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "authorization,content-type").exchange()
                .expectStatus().is2xxSuccessful()
                .expectHeader().valueEquals("Access-Control-Allow-Origin", "http://allowed.example");
    }

    @Test
    void corsPreflightFromOtherOriginGetsNoAllowOrigin() {
        web.options().uri("/api/treasury/deals").header("Origin", "http://evil.example")
                .header("Access-Control-Request-Method", "POST").exchange()
                .expectHeader().doesNotExist("Access-Control-Allow-Origin");
    }

    @Test @Order(2)
    void validTokenIsRoutedWithStrippedPathAndHeaders() throws Exception {
        String t = token();
        web.get().uri("/api/treasury/deals").header(HttpHeaders.AUTHORIZATION, "Bearer " + t).exchange()
                .expectStatus().isOk()
                .expectHeader().exists("X-Request-Id");
        RecordedRequest req = TREASURY.takeRequest(5, TimeUnit.SECONDS);
        assertThat(req).isNotNull();
        assertThat(req.getPath()).isEqualTo("/deals");
        assertThat(req.getHeader("Authorization")).isEqualTo("Bearer " + t);
        assertThat(req.getHeader("X-Request-Id")).isNotBlank();
    }

    @Test @Order(3)
    void requestIdFromClientIsPreserved() throws Exception {
        web.get().uri("/api/treasury/deals").header(HttpHeaders.AUTHORIZATION, "Bearer " + token())
                .header("X-Request-Id", "rid-123").exchange()
                .expectHeader().valueEquals("X-Request-Id", "rid-123");
        RecordedRequest req = TREASURY.takeRequest(5, TimeUnit.SECONDS);
        assertThat(req.getHeader("X-Request-Id")).isEqualTo("rid-123");
    }

    @Test @Order(8)
    void complianceRouteStripsPrefix() throws Exception {
        String t = JWT.token("u2", "zhaomin", List.of("COMPLIANCE_OFFICER"), Map.of("COMPLIANCE", "APPROVE"));
        web.get().uri("/api/compliance/alerts?status=OPEN").header(HttpHeaders.AUTHORIZATION, "Bearer " + t)
                .exchange()
                .expectStatus().isOk();
        RecordedRequest req = COMPLIANCE.takeRequest(5, TimeUnit.SECONDS);
        assertThat(req).isNotNull();
        assertThat(req.getPath()).isEqualTo("/alerts?status=OPEN");
        assertThat(req.getHeader("Authorization")).isEqualTo("Bearer " + t);
        assertThat(req.getHeader("X-Request-Id")).isNotBlank();
    }

    @Test @Order(4)
    void revokedTokenIs401() {
        String jti = UUID.randomUUID().toString();
        String t = JWT.mint(Map.of("sub", "u1", "jti", jti));
        LettuceConnectionFactory cf = new LettuceConnectionFactory(
                new RedisStandaloneConfiguration(REDIS.getHost(), REDIS.getMappedPort(6379)));
        cf.afterPropertiesSet();
        StringRedisTemplate redis = new StringRedisTemplate(cf);
        redis.opsForValue().set(RevocationKeys.revokedJti(jti), "1");
        cf.destroy();
        web.get().uri("/api/treasury/deals").header(HttpHeaders.AUTHORIZATION, "Bearer " + t).exchange()
                .expectStatus().isUnauthorized()
                .expectBody().jsonPath("$.code").isEqualTo("GW-4010");
    }

    @Test @Order(5)
    void loginIsPublic() throws Exception {
        web.post().uri("/api/iam/auth/login").bodyValue("{}").exchange().expectStatus().isOk();
        RecordedRequest req = IAM.takeRequest(5, TimeUnit.SECONDS);
        assertThat(req.getPath()).isEqualTo("/auth/login");
    }

    @Test @Order(6)
    void loginIsRateLimited() {
        boolean limited = false;
        for (int i = 0; i < 20 && !limited; i++) {
            limited = web.post().uri("/api/iam/auth/login").bodyValue("{}").exchange()
                    .returnResult(String.class).getStatus().value() == 429;
        }
        assertThat(limited).isTrue();
        web.post().uri("/api/iam/auth/login").bodyValue("{}").exchange()
                .expectStatus().isEqualTo(429)
                .expectBody().jsonPath("$.code").isEqualTo("GW-4290");
    }

    @Test @Order(7)
    void clientSentRealIpIsOverwrittenWithPeerAddress() throws Exception {
        web.get().uri("/api/treasury/deals").header(HttpHeaders.AUTHORIZATION, "Bearer " + token())
                .header("X-Real-IP", "6.6.6.6").exchange().expectStatus().isOk();
        RecordedRequest req = TREASURY.takeRequest(5, TimeUnit.SECONDS);
        assertThat(req).isNotNull();
        assertThat(req.getHeaders().values("X-Real-IP")).containsExactly("127.0.0.1");
    }

    @Test @Order(99)
    void downstreamDownReturns503Fallback() throws Exception {
        TREASURY.shutdown();
        web.get().uri("/api/treasury/deals").header(HttpHeaders.AUTHORIZATION, "Bearer " + token()).exchange()
                .expectStatus().isEqualTo(503)
                .expectBody().jsonPath("$.code").isEqualTo("GW-5030");
        web.post().uri("/api/treasury/deals").header(HttpHeaders.AUTHORIZATION, "Bearer " + token())
                .bodyValue("{}").exchange()
                .expectStatus().isEqualTo(503)
                .expectBody().jsonPath("$.code").isEqualTo("GW-5030");
    }
}
