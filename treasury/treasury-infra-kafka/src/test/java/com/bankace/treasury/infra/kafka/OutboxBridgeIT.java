package com.bankace.treasury.infra.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;

import com.bankace.common.outbox.OutboxPublisher;
import com.bankace.contracts.treasury.DealBooked;
import com.bankace.contracts.treasury.DealBookedEnvelope;
import com.bankace.contracts.treasury.DealEventTypes;
import com.bankace.contracts.treasury.DealSide;
import com.bankace.contracts.treasury.TreasuryTopics;
import com.bankace.treasury.AbstractTreasuryKafkaIT;
import com.bankace.treasury.SeedReset;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.function.Predicate;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 微服务形态的事件外发：用例经 {@code ApplicationEventPublisher} 发布信封 → {@code OutboxEventBridge} 在成交事务
 * 提交前写 outbox_event → {@code OutboxRelay} 发 Kafka。线上格式（key、消息头、信封字段）与改造前一致。
 */
@SuppressWarnings({"rawtypes", "unchecked"})
class OutboxBridgeIT extends AbstractTreasuryKafkaIT {
    @Autowired TestRestTemplate rest;
    @Autowired JdbcTemplate jdbc;
    @Autowired ApplicationEventPublisher events;
    @Autowired PlatformTransactionManager txm;
    /** 默认透传真实实现；仅 outboxWriteFailureRollsBackBooking 内打桩，MockReset.AFTER 在每个测试后复位。 */
    @MockitoSpyBean OutboxPublisher outboxPublisher;

    final String maker = JWT.token("U-chenming", "chenming", List.of("TRADER"), Map.of("TREASURY", "APPROVE"));
    final String checker = JWT.token("U-liuyang", "liuyang", List.of("RISK_MANAGER"), Map.of("TREASURY", "APPROVE"));
    final ObjectMapper json = new ObjectMapper();

    @BeforeEach
    @AfterEach
    void resetToSeed() {
        SeedReset.reset(jdbc);
    }

    // ---- helpers -----------------------------------------------------------------------------

    ResponseEntity<Map> post(String token, String url, Object body) {
        HttpHeaders h = new HttpHeaders();
        h.setBearerAuth(token);
        return rest.exchange(url, HttpMethod.POST, new HttpEntity<>(body, h), Map.class);
    }

    String submitSmallJpm(String notional) {
        Map<String, Object> r = new HashMap<>(Map.of("pair", "EUR/USD", "side", "BUY", "notional", notional,
                "spreadMethod", "PIPS", "spreadValue", "2", "counterpartyCode", "JPM_LDN", "valueDate", "2026-11-13"));
        ResponseEntity<Map> q = post(maker, "/quotes", r);
        assertThat(q.getBody().get("quoteId")).as(String.valueOf(q.getBody())).isNotNull();
        Map<String, Object> b = new HashMap<>();
        b.put("quoteId", q.getBody().get("quoteId"));
        b.put("request", r);
        b.put("clientRate", q.getBody().get("clientRate"));
        b.put("book", "FX-SPOT");
        b.put("acknowledgeWarnings", true);
        ResponseEntity<Map> s = post(maker, "/deals", b);
        assertThat(s.getStatusCode()).as(String.valueOf(s.getBody())).isEqualTo(HttpStatus.CREATED);
        return (String) s.getBody().get("dealNo");
    }

    ResponseEntity<Map> approve(String dealNo) {
        return post(checker, "/deals/" + dealNo + "/approve", Map.of("comment", "同意"));
    }

    /** 走批准用例：提交并批准一笔小额成交，返回成交号。 */
    String approveSeedDeal() {
        String no = submitSmallJpm("1900");
        ResponseEntity<Map> r = approve(no);
        assertThat(r.getStatusCode()).as(String.valueOf(r.getBody())).isEqualTo(HttpStatus.OK);
        return no;
    }

    int outboxRows(String dealNo, String eventType) {
        return jdbc.queryForObject("SELECT count(*) FROM treasury.outbox_event WHERE msg_key = ? AND event_type = ?",
                Integer.class, dealNo, eventType);
    }

    /** 从头消费主题，收集 key = dealNo 的记录，直到满足 done 或 15s 超时。 */
    List<ConsumerRecord<String, String>> records(String topic, String dealNo,
                                                  Predicate<List<ConsumerRecord<String, String>>> done) {
        Properties p = new Properties();
        p.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        p.put(ConsumerConfig.GROUP_ID_CONFIG, "outbox-bridge-it-" + UUID.randomUUID());
        p.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        p.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        p.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        List<ConsumerRecord<String, String>> out = new ArrayList<>();
        try (KafkaConsumer<String, String> c = new KafkaConsumer<>(p)) {
            c.subscribe(List.of(topic));
            long deadline = System.currentTimeMillis() + 15_000;
            while (!done.test(out) && System.currentTimeMillis() < deadline) {
                for (ConsumerRecord<String, String> rec : c.poll(Duration.ofMillis(500))) {
                    if (dealNo.equals(rec.key())) out.add(rec);
                }
            }
        }
        return out;
    }

    ConsumerRecord<String, String> awaitRecord(String topic, String dealNo, String eventType) {
        List<ConsumerRecord<String, String>> rs = records(topic, dealNo,
                l -> l.stream().anyMatch(r -> eventType.equals(header(r, "eventType"))));
        return rs.stream().filter(r -> eventType.equals(header(r, "eventType"))).findFirst()
                .orElseThrow(() -> new AssertionError("15s 内未收到 " + eventType + " key=" + dealNo));
    }

    static String header(ConsumerRecord<String, String> r, String name) {
        Header h = r.headers().lastHeader(name);
        return h == null ? null : new String(h.value(), StandardCharsets.UTF_8);
    }

    JsonNode json(ConsumerRecord<String, String> r) {
        try {
            return json.readTree(r.value());
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    static List<String> fieldNames(JsonNode n) {
        List<String> names = new ArrayList<>();
        n.fieldNames().forEachRemaining(names::add);
        return names;
    }

    static DealBookedEnvelope envelope(String dealNo) {
        DealBooked p = new DealBooked(dealNo, "FX_SPOT", DealSide.BUY, "EUR/USD", new BigDecimal("1000"),
                new BigDecimal("1.0854"), new BigDecimal("1085.40"), new BigDecimal("0.20"), new BigDecimal("1085.00"),
                "JPM_LDN", LocalDate.parse("2026-11-11"), LocalDate.parse("2026-11-13"), "FX-SPOT", null,
                "U-chenming", "U-liuyang", Instant.now(), 5, "MT300-" + dealNo);
        return new DealBookedEnvelope(UUID.randomUUID(), DealEventTypes.BOOKED, 1, "Deal", dealNo, Instant.now(),
                "service-treasury", "trace-" + dealNo, p);
    }

    // ---- tests -------------------------------------------------------------------------------

    @Test
    void outboxWireFormatUnchanged() {
        String dealNo = approveSeedDeal();
        ConsumerRecord<String, String> r = awaitRecord(TreasuryTopics.DEAL, dealNo, "DealBooked");
        assertThat(r.key()).isEqualTo(dealNo);
        assertThat(header(r, "eventType")).isEqualTo("DealBooked");
        assertThat(header(r, "eventId")).isEqualTo(json(r).get("eventId").asText());
        assertThat(fieldNames(json(r))).containsExactlyInAnyOrder("eventId", "eventType", "eventVersion",
                "aggregateType", "aggregateId", "occurredAt", "producer", "traceId", "payload");
        assertThat(json(r).get("producer").asText()).isEqualTo("service-treasury");
        assertThat(json(r).get("aggregateType").asText()).isEqualTo("Deal");
        assertThat(json(r).get("aggregateId").asText()).isEqualTo(dealNo);
        assertThat(json(r).get("eventVersion").asInt()).isEqualTo(1);
    }

    @Test
    void envelopePublishedInTxIsWrittenToOutboxWithTraceHeader() {
        String dealNo = "FX-2026-BRIDGE-" + System.nanoTime();
        DealBookedEnvelope env = envelope(dealNo);
        new TransactionTemplate(txm).executeWithoutResult(s -> events.publishEvent(env));

        Map<String, Object> row = jdbc.queryForMap("SELECT id, topic, event_type, payload->>'traceId' AS trace "
                + "FROM treasury.outbox_event WHERE msg_key = ?", dealNo);
        assertThat(row.get("id")).isEqualTo(env.eventId());
        assertThat(row.get("topic")).isEqualTo(TreasuryTopics.DEAL);
        assertThat(row.get("event_type")).isEqualTo("DealBooked");
        assertThat(row.get("trace")).isEqualTo("trace-" + dealNo);

        ConsumerRecord<String, String> r = awaitRecord(TreasuryTopics.DEAL, dealNo, "DealBooked");
        assertThat(header(r, "traceId")).isEqualTo("trace-" + dealNo);
        assertThat(header(r, "eventId")).isEqualTo(env.eventId().toString());
    }

    @Test
    void rolledBackBookingEmitsNothing() {
        // 批准一笔超限额的成交 → 业务异常回滚
        String dealNo = submitSmallJpm("100000");
        jdbc.update("UPDATE treasury.limit_line SET limit_amount = used_amount + 1 WHERE ref_key = 'SPOT'");
        ResponseEntity<Map> r = approve(dealNo);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(outboxRows(dealNo, "DealBooked")).isZero();

        // 已发布、但所在事务回滚的信封同样不进 outbox（BEFORE_COMMIT 不会触发）
        String other = "FX-2026-ROLLBACK-" + System.nanoTime();
        new TransactionTemplate(txm).executeWithoutResult(s -> {
            events.publishEvent(envelope(other));
            s.setRollbackOnly();
        });
        assertThat(jdbc.queryForObject("SELECT count(*) FROM treasury.outbox_event WHERE msg_key = ?",
                Integer.class, other)).isZero();
    }

    /** 写 outbox 失败（BEFORE_COMMIT 同事务）必须让整笔成交回滚：成交仍待复核，无分录、限额占用不变、无新 outbox 行。 */
    @Test
    void outboxWriteFailureRollsBackBooking() {
        String dealNo = submitSmallJpm("1600");
        BigDecimal usedBefore = jdbc.queryForObject("SELECT sum(used_amount) FROM treasury.limit_line", BigDecimal.class);
        int outboxBefore = jdbc.queryForObject("SELECT count(*) FROM treasury.outbox_event", Integer.class);
        int positionsBefore = jdbc.queryForObject("SELECT count(*) FROM treasury.position", Integer.class);

        // OutboxPublisher 带 @Transactional(MANDATORY) 代理：须对代理背后的 spy 打桩，否则打桩调用本身会经过事务拦截
        doThrow(new IllegalStateException("模拟 outbox 写入失败"))
                .when(AopTestUtils.<OutboxPublisher>getUltimateTargetObject(outboxPublisher)).publish(anyString(), anyString(), any());
        ResponseEntity<Map> r = approve(dealNo);

        assertThat(r.getStatusCode().is5xxServerError()).as(r.getStatusCode() + " " + r.getBody()).isTrue();
        assertThat(jdbc.queryForObject("SELECT status FROM treasury.deal WHERE deal_no = ?", String.class, dealNo))
                .isEqualTo("PENDING_REVIEW");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM treasury.journal_entry WHERE deal_no = ?",
                Integer.class, dealNo)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM treasury.mt_message WHERE deal_no = ?",
                Integer.class, dealNo)).isZero();
        assertThat(jdbc.queryForObject("SELECT sum(used_amount) FROM treasury.limit_line", BigDecimal.class))
                .isEqualByComparingTo(usedBefore);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM treasury.position", Integer.class))
                .isEqualTo(positionsBefore);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM treasury.outbox_event", Integer.class))
                .isEqualTo(outboxBefore);
        assertThat(outboxRows(dealNo, "DealBooked")).isZero();
    }

    @Test
    void submittedPrecedesBookedForSameDeal() {
        String dealNo = approveSeedDeal();
        List<ConsumerRecord<String, String>> rs = records(TreasuryTopics.DEAL, dealNo,
                l -> l.stream().anyMatch(x -> "DealBooked".equals(header(x, "eventType"))));
        assertThat(rs).extracting(x -> header(x, "eventType")).containsExactly("DealSubmitted", "DealBooked");
        assertThat(rs.get(0).partition()).isEqualTo(rs.get(1).partition());
        assertThat(rs.get(0).offset()).isLessThan(rs.get(1).offset());
    }

    @Test
    void submitCarriesRequestIdAsTraceIdInOutboxAndHeader() {
        Map<String, Object> r = new HashMap<>(Map.of("pair", "EUR/USD", "side", "BUY", "notional", "1950",
                "spreadMethod", "PIPS", "spreadValue", "2", "counterpartyCode", "JPM_LDN", "valueDate", "2026-11-13"));
        Map q = post(maker, "/quotes", r).getBody();
        HttpHeaders h = new HttpHeaders();
        h.setBearerAuth(maker);
        h.set("X-Request-Id", "bridge-trace-7");
        Map<String, Object> b = new HashMap<>(Map.of("quoteId", q.get("quoteId"), "request", r,
                "clientRate", q.get("clientRate"), "book", "FX-SPOT", "acknowledgeWarnings", true));
        ResponseEntity<Map> s = rest.exchange("/deals", HttpMethod.POST, new HttpEntity<>(b, h), Map.class);
        assertThat(s.getStatusCode()).as(String.valueOf(s.getBody())).isEqualTo(HttpStatus.CREATED);
        String dealNo = (String) s.getBody().get("dealNo");

        assertThat(jdbc.queryForObject("SELECT payload->>'traceId' FROM treasury.outbox_event "
                + "WHERE msg_key = ? AND event_type = 'DealSubmitted'", String.class, dealNo)).isEqualTo("bridge-trace-7");
        ConsumerRecord<String, String> rec = awaitRecord(TreasuryTopics.DEAL, dealNo, "DealSubmitted");
        assertThat(header(rec, "traceId")).isEqualTo("bridge-trace-7");
    }

    /** 原 treasury-infra DealSubmitRejectIT#rejectRequiresReasonAndPublishesEvent 中 DealRejected 的 outbox 断言（并延伸到 Kafka）。 */
    @Test
    void rejectWritesDealRejectedToOutboxAndKafka() {
        String dealNo = submitSmallJpm("1700");
        ResponseEntity<Map> r = post(checker, "/deals/" + dealNo + "/reject", Map.of("reason", "价格不合理"));
        assertThat(r.getStatusCode()).as(String.valueOf(r.getBody())).isEqualTo(HttpStatus.OK);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM treasury.outbox_event WHERE msg_key = ? "
                + "AND event_type = 'DealRejected' AND topic = ?", Integer.class, dealNo, TreasuryTopics.DEAL))
                .isEqualTo(1);
        ConsumerRecord<String, String> rec = awaitRecord(TreasuryTopics.DEAL, dealNo, "DealRejected");
        assertThat(rec.key()).isEqualTo(dealNo);
        assertThat(header(rec, "eventId")).isEqualTo(json(rec).get("eventId").asText());
        assertThat(json(rec).get("eventType").asText()).isEqualTo("DealRejected");
        assertThat(json(rec).path("payload").path("reason").asText()).isEqualTo("价格不合理");
        assertThat(json(rec).path("payload").path("checkerId").asText()).isEqualTo("U-liuyang");
    }

    /** 原 treasury-infra DealBookingIT#relayPublishesDealBookedToKafka（Outbox 迁入本模块）。 */
    @Test
    void relayPublishesDealBookedToKafka() throws Exception {
        String no = submitSmallJpm("1800");
        assertThat(approve(no).getStatusCode()).isEqualTo(HttpStatus.OK);
        ConsumerRecord<String, String> found = awaitRecord("bankace.treasury.deal.v1", no, "DealBooked");
        JsonNode v = new ObjectMapper().readTree(found.value());
        assertThat(v.path("eventType").asText()).isEqualTo("DealBooked");
        assertThat(v.path("aggregateId").asText()).isEqualTo(no);
        assertThat(v.path("payload").path("mt300Ref").asText()).isEqualTo("MT300-" + no);
        assertThat(v.path("payload").path("journalLines").asInt()).isEqualTo(5);
    }

    /** 原 treasury-infra BusinessCalendarIT 中 outbox_event 的断言：outbox 表只在微服务形态由本模块提供的迁移位置建出。 */
    @Test
    void outboxTableIsMigratedInTreasurySchema() {
        assertThat(jdbc.queryForObject("select count(*) from information_schema.tables "
                + "where table_schema = 'treasury' and table_name = 'outbox_event'", Integer.class)).isEqualTo(1);
    }
}
