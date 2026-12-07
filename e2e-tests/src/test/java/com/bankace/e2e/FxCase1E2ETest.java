package com.bankace.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.function.Function;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;

/**
 * FX 案例 1 端到端验收：只经 http://localhost:8080 访问运行中的栈——微服务形态为网关（scripts/run-local.sh 起），
 * 单体形态为 bankace-monolith（scripts/run-monolith.sh 起），两者对外路径相同。
 * 系统属性 {@code e2e.kafka}（默认空串）：非空时（微服务形态，如 {@code -De2e.kafka=localhost:9092}）在批准前订阅
 * 成交主题并断言收到 DealBooked（第 7 步）；为空时（单体形态没有 Kafka）直接批准、跳过第 7 步，其余断言不变。
 * 读取批准前后的限额 / 头寸 / Nostro / 合同，断言增量，保证在同一开发库上可重复运行；
 * 绝对值精确断言由 treasury-infra 的 DealBookingIT 在全新库中覆盖。
 * 合同 SVC-2026-331 容量 2,000,000 USD，连续运行前用 scripts/reset-treasury-data.sh 恢复种子值。
 * 成交入账后再验合规链路：DealBooked → service-compliance 生成 R-LARGE 告警 → zhaomin 受理 / 关闭；无权限用户 403。
 */
class FxCase1E2ETest {
    static final String GATEWAY = System.getProperty("e2e.gateway", "http://localhost:8080");
    static final String KAFKA = System.getProperty("e2e.kafka", "");
    static final String TOPIC = "bankace.treasury.deal.v1";
    static final String PASSWORD = "Bankace@2026";
    static final ObjectMapper JSON = new ObjectMapper();

    final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    // ---- HTTP helpers --------------------------------------------------------------------------

    record Resp(int status, JsonNode body, String raw) {}

    Resp call(String method, String path, String token, Object body) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(GATEWAY + path)).timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json");
        if (token != null) b.header("Authorization", "Bearer " + token);
        if (body != null) {
            b.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
        } else {
            b.method(method, HttpRequest.BodyPublishers.noBody());
        }
        HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        String raw = r.body();
        JsonNode node = raw == null || raw.isBlank() ? JSON.nullNode() : JSON.readTree(raw);
        return new Resp(r.statusCode(), node, raw);
    }

    JsonNode ok(String method, String path, String token, Object body, int expected) throws Exception {
        Resp r = call(method, path, token, body);
        assertThat(r.status()).as(method + " " + path + " → " + r.raw()).isEqualTo(expected);
        return r.body();
    }

    String login(String username) throws Exception {
        JsonNode r = ok("POST", "/api/iam/auth/login", null, Map.of("username", username, "password", PASSWORD), 200);
        String token = r.path("accessToken").asText(null);
        assertThat(token).as("登录 " + username + " 返回 accessToken").isNotBlank();
        return token;
    }

    /** 把列表响应按 key 映射为 key → 数值字段。 */
    static Map<String, BigDecimal> index(JsonNode list, Function<JsonNode, String> key, String field) {
        Map<String, BigDecimal> m = new LinkedHashMap<>();
        for (JsonNode n : list) m.put(key.apply(n), n.path(field).decimalValue());
        return m;
    }

    record Snapshot(Map<String, BigDecimal> limitUsed, Map<String, BigDecimal> positions,
            Map<String, BigDecimal> nostro, Map<String, BigDecimal> contractUsed) {}

    Snapshot snapshot(String token) throws Exception {
        return new Snapshot(
                index(ok("GET", "/api/treasury/limits", token, null, 200), n -> n.path("refKey").asText(), "used"),
                index(ok("GET", "/api/treasury/positions", token, null, 200), n -> n.path("currency").asText(), "amount"),
                index(ok("GET", "/api/treasury/nostro", token, null, 200), n -> n.path("currency").asText(), "balance"),
                index(ok("GET", "/api/treasury/contracts", token, null, 200), n -> n.path("contractNo").asText(),
                        "usedUsd"));
    }

    static BigDecimal delta(Map<String, BigDecimal> before, Map<String, BigDecimal> after, String key) {
        return after.getOrDefault(key, BigDecimal.ZERO).subtract(before.getOrDefault(key, BigDecimal.ZERO));
    }

    // ---- Kafka helpers -------------------------------------------------------------------------

    /** 新随机消费组、latest：在批准之前完成分区分配并定位到末尾，之后只会看到本次产生的事件。 */
    KafkaConsumer<String, String> subscribeAtEnd() {
        Properties p = new Properties();
        p.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA);
        p.put(ConsumerConfig.GROUP_ID_CONFIG, "e2e-fx-case1-" + UUID.randomUUID());
        p.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "latest");
        p.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");
        p.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        p.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        KafkaConsumer<String, String> c = new KafkaConsumer<>(p);
        c.subscribe(List.of(TOPIC));
        long deadline = System.currentTimeMillis() + 30_000;
        while (c.assignment().isEmpty() && System.currentTimeMillis() < deadline) {
            c.poll(Duration.ofMillis(200));
        }
        assertThat(c.assignment()).as("Kafka 消费者 30s 内完成分区分配").isNotEmpty();
        for (TopicPartition tp : c.assignment()) c.position(tp); // 强制解析 latest 偏移
        return c;
    }

    static ConsumerRecord<String, String> awaitDealBooked(KafkaConsumer<String, String> c, String dealNo) {
        long deadline = System.currentTimeMillis() + 30_000;
        while (System.currentTimeMillis() < deadline) {
            for (ConsumerRecord<String, String> rec : c.poll(Duration.ofMillis(500))) {
                Header h = rec.headers().lastHeader("eventType");
                if (dealNo.equals(rec.key()) && h != null
                        && "DealBooked".equals(new String(h.value(), StandardCharsets.UTF_8))) {
                    return rec;
                }
            }
        }
        return null;
    }

    // ---- Compliance helpers --------------------------------------------------------------------

    /** 轮询 30s：按 sourceRef 定位本笔成交的 OPEN R-LARGE 告警，返回 alertNo；超时返回 null。 */
    String awaitLargeAlert(String token, String dealNo) throws Exception {
        String path = "/api/compliance/alerts?subject=CITI_FX&rule=R-LARGE&status=OPEN&sourceRef=" + dealNo;
        long deadline = System.currentTimeMillis() + 30_000;
        while (System.currentTimeMillis() < deadline) {
            JsonNode list = ok("GET", path, token, null, 200);
            if (list.size() > 0) {
                assertThat(list).as("同一笔成交只应有一条 R-LARGE 告警").hasSize(1);
                return list.get(0).path("alertNo").asText();
            }
            Thread.sleep(500);
        }
        return null;
    }

    // ---- test ----------------------------------------------------------------------------------

    @Test
    void fxCase1EndToEndThroughGateway() throws Exception {
        // 1. 经办 chenming 登录 → 询价（案例 1：EUR/USD 客户买 1,000,000 EUR，2 pips，Citi FX，合同 SVC-2026-331）
        String maker = login("chenming");
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("pair", "EUR/USD");
        request.put("side", "BUY");
        request.put("notional", "1000000");
        request.put("spreadMethod", "PIPS");
        request.put("spreadValue", "2");
        request.put("counterpartyCode", "CITI_FX");
        request.put("valueDate", "2026-11-13");
        request.put("contractNo", "SVC-2026-331");

        JsonNode quote = ok("POST", "/api/treasury/quotes", maker, request, 200);
        assertThat(quote.path("clientRate").decimalValue()).isEqualByComparingTo("1.0854");
        assertThat(quote.path("counterAmount").decimalValue()).isEqualByComparingTo("1085400");
        assertThat(quote.path("spreadIncome").decimalValue()).isEqualByComparingTo("200");
        assertThat(quote.path("usdEquivalent").decimalValue()).isEqualByComparingTo("1085000");

        // 2. 提交成交 → PENDING_REVIEW
        Map<String, Object> submit = new LinkedHashMap<>();
        submit.put("quoteId", quote.path("quoteId").asText());
        submit.put("request", request);
        submit.put("clientRate", quote.path("clientRate").decimalValue());
        submit.put("book", "FX-SPOT");
        submit.put("acknowledgeWarnings", true);
        JsonNode deal = ok("POST", "/api/treasury/deals", maker, submit, 201);
        String dealNo = deal.path("dealNo").asText();
        assertThat(dealNo).isNotBlank();
        assertThat(deal.path("status").asText()).isEqualTo("PENDING_REVIEW");

        // 3. 复核 liuyang 登录；记录批准前快照；配置了 e2e.kafka 时 Kafka 订阅定位到末尾后再批准，否则直接批准
        String checker = login("liuyang");
        Snapshot before = snapshot(checker);
        JsonNode approved;
        ConsumerRecord<String, String> booked = null;
        if (KAFKA.isBlank()) {
            System.out.println("e2e.kafka 未设置，跳过第 7 步 Kafka 断言");
            approved = ok("POST", "/api/treasury/deals/" + dealNo + "/approve", checker, Map.of("comment", "同意"), 200);
        } else {
            try (KafkaConsumer<String, String> consumer = subscribeAtEnd()) {
                approved = ok("POST", "/api/treasury/deals/" + dealNo + "/approve", checker, Map.of("comment", "同意"), 200);
                booked = awaitDealBooked(consumer, dealNo);
            }
        }
        assertThat(approved.path("dealNo").asText()).isEqualTo(dealNo);
        assertThat(approved.path("journalLines").asInt()).isEqualTo(5);
        assertThat(approved.path("mt300Ref").asText()).isEqualTo("MT300-" + dealNo);

        // 4. 分录：5 行，金额同 Task 13
        JsonNode journal = ok("GET", "/api/treasury/journal-entries?dealNo=" + dealNo, checker, null, 200);
        List<String> lines = new ArrayList<>();
        for (JsonNode j : journal) {
            lines.add(j.path("dc").asText() + "," + j.path("accountCode").asText() + "," + j.path("currency").asText()
                    + "," + j.path("amount").decimalValue().setScale(2).toPlainString());
        }
        assertThat(lines).containsExactly(
                "D,1801,EUR,1000000.00",
                "C,2101,EUR,1000000.00",
                "D,2101,USD,1085400.00",
                "C,1801,USD,1085200.00",
                "C,6011,USD,200.00");

        // 5. 增量：头寸 / 限额 / Nostro / 合同
        Snapshot after = snapshot(checker);
        assertThat(delta(before.positions(), after.positions(), "EUR")).isEqualByComparingTo("-1000000");
        assertThat(delta(before.limitUsed(), after.limitUsed(), "FX_ALL")).isEqualByComparingTo("1085000");
        assertThat(delta(before.limitUsed(), after.limitUsed(), "CITI_FX")).isEqualByComparingTo("1085000");
        assertThat(delta(before.limitUsed(), after.limitUsed(), "SPOT")).isEqualByComparingTo("1085000");
        assertThat(delta(before.nostro(), after.nostro(), "EUR")).isEqualByComparingTo("-1000000");
        assertThat(delta(before.nostro(), after.nostro(), "USD")).isEqualByComparingTo("1085400");
        assertThat(delta(before.contractUsed(), after.contractUsed(), "SVC-2026-331")).isEqualByComparingTo("1085000");

        // 6. MT300 报文
        JsonNode mts = ok("GET", "/api/treasury/mt-messages?dealNo=" + dealNo, checker, null, 200);
        assertThat(mts).hasSize(1);
        assertThat(mts.get(0).path("body").asText())
                .contains(":32B:USD1085400,", ":33B:EUR1000000,", ":36:1,0854", ":87A:CITIUS33");

        // 7. Kafka（仅 e2e.kafka 非空）：30s 内收到 key=dealNo、eventType=DealBooked
        if (!KAFKA.isBlank()) {
            assertThat(booked).as("30s 内收到 DealBooked key=" + dealNo).isNotNull();
            JsonNode event = JSON.readTree(booked.value());
            assertThat(event.path("eventType").asText()).isEqualTo("DealBooked");
            assertThat(event.path("aggregateId").asText()).isEqualTo(dealNo);
        }

        // 8. 合规：30s 内出现本笔成交的 R-LARGE 告警（OPEN，对手 CITI_FX，USD 等值 1,085,000）
        //    开发库中有大量历史 CITI_FX R-LARGE 告警，故按 sourceRef=dealNo 定位
        String officer = login("zhaomin");
        String alertNo = awaitLargeAlert(officer, dealNo);
        assertThat(alertNo).as("30s 内出现 sourceRef=" + dealNo + " 的 OPEN R-LARGE 告警").isNotNull();
        JsonNode alert = ok("GET", "/api/compliance/alerts/" + alertNo, officer, null, 200);
        assertThat(alert.path("ruleCode").asText()).isEqualTo("R-LARGE");
        assertThat(alert.path("subjectCode").asText()).isEqualTo("CITI_FX");
        assertThat(alert.path("status").asText()).isEqualTo("OPEN");
        assertThat(alert.path("totalUsdAmount").decimalValue()).isEqualByComparingTo("1085000");
        List<String> alertRefs = new ArrayList<>();
        for (JsonNode t : alert.path("txns")) alertRefs.add(t.path("sourceRef").asText());
        assertThat(alertRefs).containsExactly(dealNo);

        JsonNode monitored = ok("GET", "/api/compliance/monitored-transactions?sourceRef=" + dealNo, officer, null,
                200);
        assertThat(monitored).hasSize(1);
        List<String> hits = new ArrayList<>();
        for (JsonNode h : monitored.get(0).path("hits")) hits.add(h.asText());
        assertThat(hits).contains("R-LARGE", "R-ROUND");

        //    zhaomin 受理 → 关闭（FALSE_POSITIVE）→ 详情 CLOSED
        ok("POST", "/api/compliance/alerts/" + alertNo + "/accept", officer, null, 200);
        ok("POST", "/api/compliance/alerts/" + alertNo + "/close", officer,
                Map.of("disposition", "FALSE_POSITIVE", "comment", "e2e：案例 1 正常客盘交易"), 200);
        JsonNode closed = ok("GET", "/api/compliance/alerts/" + alertNo, officer, null, 200);
        assertThat(closed.path("status").asText()).isEqualTo("CLOSED");
        assertThat(closed.path("disposition").asText()).isEqualTo("FALSE_POSITIVE");

        //    经办 chenming 无合规权限 → 403
        assertThat(call("GET", "/api/compliance/alerts", maker, null).status()).isEqualTo(403);

        // 9. 经办登出后同一令牌访问 → 401
        ok("GET", "/api/treasury/deals", maker, null, 200);
        Resp logout = call("POST", "/api/iam/auth/logout", maker, null);
        assertThat(logout.status()).as("登出 → " + logout.raw()).isIn(200, 204);
        assertThat(call("GET", "/api/treasury/deals", maker, null).status()).isEqualTo(401);
    }
}
