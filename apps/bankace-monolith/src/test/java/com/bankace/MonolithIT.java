package com.bankace;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockingDetails;

import com.bankace.compliance.application.IngestDealUseCase;
import com.bankace.monolith.IncompletePublicationResubmitter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * 单体装配集成测试（PostgreSQL + Redis，无 Kafka / Nacos / 网关）：
 * 路径前缀与网关 StripPrefix=2 等效；成交 → 合规告警经 Modulith 进程内投递；合规侧基础设施故障不影响成交，
 * 由 {@link IncompletePublicationResubmitter} 补投。
 * <p>端口：{@code bankace.security.jwk-set-uri} 用 {@code ${server.port}} 指向本进程（application.yml 原值），
 * 启动期就要解析，故与 IAM 的 IT 一样预先选定空闲端口（DEFINED_PORT），而非 RANDOM_PORT（server.port=0）。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT)
class MonolithIT {
    static final String PASSWORD = "Bankace@2026";
    static final ObjectMapper JSON = new ObjectMapper();

    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16");
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7").withExposedPorts(6379);
    static final int PORT = freePort();
    static Path privatePem;
    static Path publicPem;

    static {
        PG.start();
        REDIS.start();
        try {
            KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
            g.initialize(2048);
            KeyPair kp = g.generateKeyPair();
            Path dir = Files.createTempDirectory("monolith-test-keys");
            privatePem = dir.resolve("private.pem");
            publicPem = dir.resolve("public.pem");
            Files.writeString(privatePem, pem("PRIVATE KEY", kp.getPrivate().getEncoded()));
            Files.writeString(publicPem, pem("PUBLIC KEY", kp.getPublic().getEncoded()));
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
        r.add("bankace.iam.jwt.private-key", () -> "file:" + privatePem);
        r.add("bankace.iam.jwt.public-key", () -> "file:" + publicPem);
        r.add("server.port", () -> PORT);
        // 重投任务只投早于该间隔的未完成发布；缩短以免测试等待 30s
        r.add("bankace.events.resubmit-interval", () -> "2s");
        // 调度周期单独拉长：补投只由用例显式调用 resubmit() 触发
        r.add("bankace.events.resubmit-period", () -> "1h");
    }

    @Autowired TestRestTemplate rest;
    @Autowired JdbcTemplate jdbc;
    @Autowired IncompletePublicationResubmitter resubmitter;
    @MockitoSpyBean IngestDealUseCase ingest;

    String maker;
    String checker;
    String officer;

    /** 案例 1 每笔占用合同 SVC-2026-331（容量 2,000,000 USD）1,085,000：每个用例前恢复种子值。 */
    @BeforeEach
    void setUp() {
        jdbc.update("UPDATE treasury.purpose_contract SET used_usd = 0 WHERE contract_no = 'SVC-2026-331'");
        maker = login("chenming");
        checker = login("liuyang");
        officer = login("zhaomin");
    }

    // ---- HTTP helpers --------------------------------------------------------------------------

    record Resp(int status, JsonNode body) {
        JsonNode get(String field) {
            return body.path(field);
        }
    }

    Resp call(HttpMethod method, String path, String token, Object body) {
        HttpHeaders h = new HttpHeaders();
        h.setAccept(java.util.List.of(MediaType.APPLICATION_JSON));
        if (token != null) h.setBearerAuth(token);
        if (body != null) h.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> r = rest.exchange(path, method, new HttpEntity<>(body, h), String.class);
        try {
            String raw = r.getBody();
            return new Resp(r.getStatusCode().value(),
                    raw == null || raw.isBlank() ? JSON.nullNode() : JSON.readTree(raw));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    Resp post(String path, Object body) {
        return call(HttpMethod.POST, path, null, body);
    }

    Resp post(String path, String token, Object body) {
        return call(HttpMethod.POST, path, token, body);
    }

    Resp get(String path, String token) {
        return call(HttpMethod.GET, path, token, null);
    }

    static Map<String, String> creds(String username) {
        return Map.of("username", username, "password", PASSWORD);
    }

    String login(String username) {
        Resp r = post("/api/iam/auth/login", creds(username));
        assertThat(r.status()).as("登录 " + username + " → " + r.body()).isEqualTo(200);
        return r.get("accessToken").asText();
    }

    /** FX 案例 1：EUR/USD 客户买 1,000,000 EUR，2 pips，CITI_FX，合同 SVC-2026-331 → USD 等值 1,085,000。 */
    String submitCase1() {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("pair", "EUR/USD");
        request.put("side", "BUY");
        request.put("notional", "1000000");
        request.put("spreadMethod", "PIPS");
        request.put("spreadValue", "2");
        request.put("counterpartyCode", "CITI_FX");
        request.put("valueDate", "2026-11-13");
        request.put("contractNo", "SVC-2026-331");
        Resp quote = post("/api/treasury/quotes", maker, request);
        assertThat(quote.status()).as(String.valueOf(quote.body())).isEqualTo(200);
        assertThat(quote.get("usdEquivalent").decimalValue()).isEqualByComparingTo("1085000");

        Map<String, Object> submit = new LinkedHashMap<>();
        submit.put("quoteId", quote.get("quoteId").asText());
        submit.put("request", request);
        submit.put("clientRate", quote.get("clientRate").decimalValue());
        submit.put("book", "FX-SPOT");
        submit.put("acknowledgeWarnings", true);
        Resp deal = post("/api/treasury/deals", maker, submit);
        assertThat(deal.status()).as(String.valueOf(deal.body())).isEqualTo(201);
        assertThat(deal.get("status").asText()).isEqualTo("PENDING_REVIEW");
        return deal.get("dealNo").asText();
    }

    Resp approve(String dealNo) {
        return post("/api/treasury/deals/" + dealNo + "/approve", checker, Map.of("comment", "同意"));
    }

    JsonNode deal(String dealNo) {
        Resp r = get("/api/treasury/deals/" + dealNo, checker);
        assertThat(r.status()).isEqualTo(200);
        return r.body();
    }

    JsonNode alerts(String query) {
        Resp r = get("/api/compliance/alerts?" + query, officer);
        assertThat(r.status()).as(String.valueOf(r.body())).isEqualTo(200);
        return r.body();
    }

    int incompletePublications(String dealNo) {
        return jdbc.queryForObject("SELECT count(*) FROM platform.event_publication WHERE completion_date IS NULL "
                + "AND serialized_event LIKE ?", Integer.class, "%" + dealNo + "%");
    }

    long ingestCalls() {
        return mockingDetails(ingest).getInvocations().stream()
                .filter(i -> i.getMethod().getName().equals("ingest")).count();
    }

    // ---- tests ---------------------------------------------------------------------------------

    @Test
    void monolithPathParity() {
        assertThat(post("/api/iam/auth/login", creds("chenming")).status()).isEqualTo(200);
        assertThat(get("/api/treasury/deals", null).status()).isEqualTo(401);
        assertThat(get("/api/treasury/deals", maker).status()).isEqualTo(200);
        assertThat(get("/deals", maker).status()).isEqualTo(404);
        assertThat(get("/api/iam/.well-known/jwks.json", null).status()).isEqualTo(200);
        assertThat(get("/.well-known/jwks.json", null).status()).isEqualTo(401);
        assertThat(get("/api/compliance/alerts", officer).status()).isEqualTo(200);
        assertThat(get("/api/iam/me", maker).status()).isEqualTo(200);
        assertThat(get("/actuator/health", null).status()).isEqualTo(200);
    }

    /** 单体无网关：客户端自带的 X-Real-IP 必须被直连对端地址覆盖（同网关 RealIpGlobalFilter），登录日志不得记伪造值。 */
    @Test
    void forgedRealIpIsOverwrittenWithPeerAddress() {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        h.set("X-Real-IP", "6.6.6.6");
        ResponseEntity<String> r = rest.exchange("/api/iam/auth/login", HttpMethod.POST,
                new HttpEntity<>(creds("chenming"), h), String.class);
        assertThat(r.getStatusCode().value()).isEqualTo(200);
        String ip = jdbc.queryForObject("SELECT ip FROM iam.iam_login_log WHERE username = 'chenming' "
                + "ORDER BY id DESC LIMIT 1", String.class);
        assertThat(ip).isNotEqualTo("6.6.6.6").isIn("127.0.0.1", "0:0:0:0:0:0:0:1");
    }

    @Test
    void dealBookedRaisesComplianceAlertInProcess() {
        String dealNo = submitCase1();
        Resp approved = approve(dealNo);
        assertThat(approved.status()).as(String.valueOf(approved.body())).isEqualTo(200);
        await().atMost(30, SECONDS).untilAsserted(() ->
                assertThat(alerts("sourceRef=" + dealNo + "&rule=R-LARGE")).hasSize(1));
        JsonNode alert = alerts("sourceRef=" + dealNo + "&rule=R-LARGE").get(0);
        assertThat(alert.path("subjectCode").asText()).isEqualTo("CITI_FX");
        assertThat(alert.path("status").asText()).isEqualTo("OPEN");
        await().atMost(5, SECONDS).untilAsserted(() -> assertThat(incompletePublications(dealNo)).isZero());
    }

    @Test
    void monolithComplianceFailureDoesNotAffectBooking() {
        doThrow(new CannotGetJdbcConnectionException("compliance db down"))
                .doCallRealMethod()
                .when(ingest).ingest(any());
        String dealNo = submitCase1();

        assertThat(approve(dealNo).status()).isEqualTo(200);
        // 已入账成交的状态为 ACTIVE（DealStatus 无 BOOKED；入账由 DealBooked 事件表示）
        assertThat(deal(dealNo).get("status").asText()).isEqualTo("ACTIVE");

        // 首次投递遇基础设施故障：发布保持未完成，合规侧暂无告警
        await().atMost(10, SECONDS).until(() -> ingestCalls() >= 1);
        await().atMost(5, SECONDS).untilAsserted(() -> assertThat(incompletePublications(dealNo)).isEqualTo(1));
        assertThat(alerts("sourceRef=" + dealNo)).isEmpty();

        // 只重投早于间隔（测试 2s）的发布：等过间隔再触发
        await().pollDelay(2500, java.util.concurrent.TimeUnit.MILLISECONDS).atMost(5, SECONDS).until(() -> true);
        assertThat(ingestCalls()).as("补投前只投递过一次").isEqualTo(1);
        assertThat(alerts("sourceRef=" + dealNo)).isEmpty();
        resubmitter.resubmit();
        await().atMost(30, SECONDS).untilAsserted(() -> assertThat(alerts("sourceRef=" + dealNo)).hasSize(1));
        await().atMost(5, SECONDS).untilAsserted(() -> assertThat(incompletePublications(dealNo)).isZero());
    }

    private static int freePort() {
        try (java.net.ServerSocket s = new java.net.ServerSocket(0)) {
            return s.getLocalPort();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String pem(String type, byte[] der) {
        return "-----BEGIN " + type + "-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(der)
                + "\n-----END " + type + "-----\n";
    }
}
