package com.bankace.treasury.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import com.bankace.treasury.AbstractTreasuryIT;
import com.bankace.treasury.clearing.Mt300Builder;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * 批准级联集成测试。共享 Testcontainers 库：本类会改动限额已用额、对手余额、Nostro、合同已用额与头寸，
 * 因此 @BeforeEach / @AfterEach 都把这些行重置为 V3 种子值（头寸表清空），使
 * (1) approveCase1CascadesExactNumbers 能以种子为基准断言绝对值；(2) 不影响共享库的其它 IT 类。
 */
@SuppressWarnings({"rawtypes", "unchecked"})
class DealBookingIT extends AbstractTreasuryIT {
    @Autowired TestRestTemplate rest;
    @Autowired JdbcTemplate jdbc;
    @MockitoSpyBean Mt300Builder mt300Builder;

    final String maker = JWT.token("U-chenming", "chenming", List.of("TRADER"), Map.of("TREASURY", "APPROVE"));
    final String checker = JWT.token("U-liuyang", "liuyang", List.of("RISK_MANAGER"), Map.of("TREASURY", "APPROVE"));
    final String operator = JWT.token("U-wangfang", "wangfang", List.of("TRADER"), Map.of("TREASURY", "OPERATE"));

    @BeforeEach
    @AfterEach
    void resetToSeed() {
        jdbc.update("UPDATE limit_line SET limit_amount = s.l, used_amount = s.u FROM (VALUES "
                + "('GROUP','FX_ALL',30000000,9200000),('COUNTERPARTY','CITI_FX',8000000,2400000),"
                + "('COUNTERPARTY','JPM_LDN',6000000,5100000),('PRODUCT','SPOT',12000000,3200000),"
                + "('PRODUCT','FORWARD',10000000,4600000),('PRODUCT','SWAP',8000000,2100000),"
                + "('TENOR','FWD_1Y_PLUS',5000000,1200000)) s(lv, rk, l, u) "
                + "WHERE limit_line.level = s.lv AND limit_line.ref_key = s.rk");
        jdbc.update("DELETE FROM counterparty_balance");
        jdbc.update("INSERT INTO counterparty_balance (counterparty_code, currency, balance) VALUES "
                + "('CITI_FX','USD',5000000),('CITI_FX','EUR',2000000),('JPM_LDN','USD',10000000),"
                + "('JPM_LDN','EUR',5000000),('JPM_LDN','GBP',3000000)");
        jdbc.update("UPDATE nostro_account SET balance = s.b FROM (VALUES ('USD',50000000),('EUR',20000000),"
                + "('GBP',10000000),('CNY',50000000),('KZT',5000000000)) s(c, b) WHERE nostro_account.currency = s.c");
        jdbc.update("UPDATE purpose_contract SET used_usd = 0 WHERE contract_no = 'SVC-2026-331'");
        jdbc.update("DELETE FROM position");
    }

    // ---- helpers -----------------------------------------------------------------------------

    ResponseEntity<Map> post(String token, String url, Object body) {
        HttpHeaders h = new HttpHeaders();
        if (token != null) h.setBearerAuth(token);
        return rest.exchange(url, HttpMethod.POST, new HttpEntity<>(body, h), Map.class);
    }

    static Map<String, Object> req(String cp, String notional, String contractNo) {
        Map<String, Object> r = new HashMap<>(Map.of("pair", "EUR/USD", "side", "BUY", "notional", notional,
                "spreadMethod", "PIPS", "spreadValue", "2", "counterpartyCode", cp, "valueDate", "2026-11-13"));
        if (contractNo != null) r.put("contractNo", contractNo);
        return r;
    }

    String submit(Map<String, Object> r) {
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

    String case1() { return submit(req("CITI_FX", "1000000", "SVC-2026-331")); }

    String smallJpm(String notional) { return submit(req("JPM_LDN", notional, null)); }

    ResponseEntity<Map> approve(String token, String dealNo) {
        return post(token, "/deals/" + dealNo + "/approve", Map.of("comment", "同意"));
    }

    BigDecimal used(String refKey) {
        return jdbc.queryForObject("SELECT used_amount FROM limit_line WHERE ref_key = ?", BigDecimal.class, refKey);
    }

    BigDecimal ratio(String refKey) {
        return jdbc.queryForObject("SELECT used_amount * 100 / limit_amount FROM limit_line WHERE ref_key = ?",
                BigDecimal.class, refKey).setScale(2, RoundingMode.HALF_UP);
    }

    BigDecimal one(String sql, Object... args) {
        return jdbc.queryForObject(sql, BigDecimal.class, args);
    }

    int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    // ---- tests -------------------------------------------------------------------------------

    @Test
    void approveCase1CascadesExactNumbers() {
        String no = case1();
        ResponseEntity<Map> r = approve(checker, no);
        assertThat(r.getStatusCode()).as(String.valueOf(r.getBody())).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody().get("dealNo")).isEqualTo(no);
        assertThat(r.getBody().get("journalLines")).isEqualTo(5);
        assertThat(r.getBody().get("mt300Ref")).isEqualTo("MT300-" + no);
        assertThat((String) r.getBody().get("message")).contains("5 条会计分录", "MT300-" + no);

        List<String> lines = jdbc.query("SELECT dc, account_code, currency, amount, memo FROM journal_entry "
                        + "WHERE deal_no = ? ORDER BY line_no",
                (rs, i) -> rs.getString(1) + "," + rs.getString(2) + "," + rs.getString(3) + ","
                        + rs.getBigDecimal(4).toPlainString() + "," + rs.getString(5), no);
        String memo = no + " · SVC-2026-331";
        assertThat(lines).containsExactly(
                "D,1801,EUR,1000000.00," + memo,
                "C,2101,EUR,1000000.00," + memo,
                "D,2101,USD,1085400.00," + memo,
                "C,1801,USD,1085200.00," + memo,
                "C,6011,USD,200.00," + memo);

        assertThat(one("SELECT amount FROM position WHERE currency = 'EUR'")).isEqualByComparingTo("-1000000.00");
        assertThat(one("SELECT amount FROM position WHERE currency = 'USD'")).isEqualByComparingTo("1085400.00");

        assertThat(used("FX_ALL")).isEqualByComparingTo("10285000.00");
        assertThat(used("CITI_FX")).isEqualByComparingTo("3485000.00");
        assertThat(used("SPOT")).isEqualByComparingTo("4285000.00");
        assertThat(ratio("FX_ALL")).isEqualByComparingTo("34.28");
        assertThat(ratio("CITI_FX")).isEqualByComparingTo("43.56");
        assertThat(ratio("SPOT")).isEqualByComparingTo("35.71");
        assertThat(count("SELECT count(*) FROM limit_usage WHERE deal_no = ? AND usage_type = 'CONSUME' "
                + "AND amount = 1085000", no)).isEqualTo(3);

        assertThat(one("SELECT balance FROM nostro_account WHERE currency = 'EUR'")).isEqualByComparingTo("19000000.00");
        assertThat(one("SELECT balance FROM nostro_account WHERE currency = 'USD'")).isEqualByComparingTo("51085400.00");

        assertThat(one("SELECT balance FROM counterparty_balance WHERE counterparty_code = 'CITI_FX' AND currency = 'USD'"))
                .isEqualByComparingTo("3914600.00");
        assertThat(one("SELECT balance FROM counterparty_balance WHERE counterparty_code = 'CITI_FX' AND currency = 'EUR'"))
                .isEqualByComparingTo("3000000.00");

        assertThat(one("SELECT used_usd FROM purpose_contract WHERE contract_no = 'SVC-2026-331'"))
                .isEqualByComparingTo("1085000.00");
        assertThat(count("SELECT count(*) FROM contract_deal_link WHERE contract_no = 'SVC-2026-331' AND deal_no = ? "
                + "AND amount_usd = 1085000", no)).isEqualTo(1);

        Map<String, Object> mt = jdbc.queryForMap("SELECT status, msg_type, body FROM mt_message WHERE ref = ?", "MT300-" + no);
        assertThat(mt.get("status")).isEqualTo("PENDING_SEND");
        assertThat(mt.get("msg_type")).isEqualTo("MT300");
        assertThat((String) mt.get("body")).contains(":20:" + no, ":32B:USD1085400,", ":33B:EUR1000000,",
                ":36:1,0854", ":82A:BKACKZKA", ":87A:CITIUS33", ":30T:20261111", ":30V:20261113");

        Map<String, Object> deal = jdbc.queryForMap("SELECT status, checker_id, checker_name, approved_at FROM deal "
                + "WHERE deal_no = ?", no);
        assertThat(deal.get("status")).isEqualTo("ACTIVE");
        assertThat(deal.get("checker_id")).isEqualTo("U-liuyang");
        assertThat(deal.get("checker_name")).isEqualTo("liuyang");
        assertThat(deal.get("approved_at")).isNotNull();
        assertThat(count("SELECT count(*) FROM deal_audit WHERE deal_no = ? AND action = 'APPROVE' "
                + "AND user_id = 'U-liuyang' AND role = 'RISK_MANAGER' AND comment = '同意'", no)).isEqualTo(1);

        assertThat(count("SELECT count(*) FROM outbox_event WHERE msg_key = ? AND event_type = 'DealBooked' "
                + "AND topic = 'bankace.treasury.deal.v1'", no)).isEqualTo(1);
        Map<String, Object> p = jdbc.queryForMap("SELECT payload->'payload'->>'journalLines' AS jl, "
                + "payload->'payload'->>'mt300Ref' AS ref, payload->'payload'->>'checkerId' AS checker, "
                + "payload->'payload'->>'contractNo' AS contract FROM outbox_event "
                + "WHERE msg_key = ? AND event_type = 'DealBooked'", no);
        assertThat(p.get("jl")).isEqualTo("5");
        assertThat(p.get("ref")).isEqualTo("MT300-" + no);
        assertThat(p.get("checker")).isEqualTo("U-liuyang");
        assertThat(p.get("contract")).isEqualTo("SVC-2026-331");
    }

    @Test
    void failureMidCascadeRollsBackEverything() {
        String no = case1();
        BigDecimal fxAll = used("FX_ALL"), citi = used("CITI_FX"), spot = used("SPOT");
        doThrow(new IllegalStateException("模拟 MT300 生成失败")).when(mt300Builder).build(any(), any(), any());

        ResponseEntity<Map> r = approve(checker, no);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);

        assertThat(count("SELECT count(*) FROM journal_entry WHERE deal_no = ?", no)).isZero();
        assertThat(count("SELECT count(*) FROM limit_usage WHERE deal_no = ?", no)).isZero();
        assertThat(count("SELECT count(*) FROM mt_message WHERE deal_no = ?", no)).isZero();
        assertThat(count("SELECT count(*) FROM contract_deal_link WHERE deal_no = ?", no)).isZero();
        assertThat(count("SELECT count(*) FROM position")).isZero();
        assertThat(used("FX_ALL")).isEqualByComparingTo(fxAll);
        assertThat(used("CITI_FX")).isEqualByComparingTo(citi);
        assertThat(used("SPOT")).isEqualByComparingTo(spot);
        assertThat(one("SELECT balance FROM nostro_account WHERE currency = 'EUR'")).isEqualByComparingTo("20000000");
        assertThat(one("SELECT balance FROM counterparty_balance WHERE counterparty_code = 'CITI_FX' AND currency = 'USD'"))
                .isEqualByComparingTo("5000000");
        assertThat(one("SELECT used_usd FROM purpose_contract WHERE contract_no = 'SVC-2026-331'")).isEqualByComparingTo("0");
        assertThat(count("SELECT count(*) FROM outbox_event WHERE msg_key = ? AND event_type = 'DealBooked'", no)).isZero();
        assertThat(jdbc.queryForObject("SELECT status FROM deal WHERE deal_no = ?", String.class, no))
                .isEqualTo("PENDING_REVIEW");
        assertThat(count("SELECT count(*) FROM deal_audit WHERE deal_no = ? AND action = 'APPROVE'", no)).isZero();
    }

    List<ResponseEntity<Map>> concurrently(List<String> dealNos) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(dealNos.size());
        try {
            CountDownLatch go = new CountDownLatch(1);
            List<Future<ResponseEntity<Map>>> fs = new ArrayList<>();
            for (String no : dealNos) {
                fs.add(pool.submit(() -> {
                    go.await();
                    return approve(checker, no);
                }));
            }
            go.countDown();
            List<ResponseEntity<Map>> out = new ArrayList<>();
            for (Future<ResponseEntity<Map>> f : fs) out.add(f.get());
            return out;
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void concurrentApproveSameDealBooksOnce() throws Exception {
        String no = smallJpm("1500");
        List<ResponseEntity<Map>> rs = concurrently(List.of(no, no));
        assertThat(rs).extracting(ResponseEntity::getStatusCode)
                .containsExactlyInAnyOrder(HttpStatus.OK, HttpStatus.CONFLICT);
        ResponseEntity<Map> conflict = rs.stream().filter(x -> x.getStatusCode() == HttpStatus.CONFLICT).findFirst().orElseThrow();
        assertThat(conflict.getBody().get("code")).isEqualTo("TRE-4091");
        assertThat(count("SELECT count(*) FROM journal_entry WHERE deal_no = ?", no)).isEqualTo(5);
        assertThat(count("SELECT count(*) FROM limit_usage WHERE deal_no = ?", no)).isEqualTo(3);
        assertThat(count("SELECT count(*) FROM outbox_event WHERE msg_key = ? AND event_type = 'DealBooked'", no)).isEqualTo(1);
    }

    @Test
    void concurrentApprovalsCannotJointlyExceedLimit() throws Exception {
        String a = smallJpm("100000");
        String b = smallJpm("100000");
        BigDecimal spotUsed = used("SPOT");
        BigDecimal usdEq = new BigDecimal("108500.00");
        // 单笔不超、两笔合计超：limit = used + 1.5 × 108,500
        jdbc.update("UPDATE limit_line SET limit_amount = ? WHERE ref_key = 'SPOT'",
                spotUsed.add(usdEq.multiply(new BigDecimal("1.5"))));

        List<ResponseEntity<Map>> rs = concurrently(List.of(a, b));
        assertThat(rs).extracting(ResponseEntity::getStatusCode)
                .containsExactlyInAnyOrder(HttpStatus.OK, HttpStatus.UNPROCESSABLE_ENTITY);
        ResponseEntity<Map> failed = rs.stream()
                .filter(x -> x.getStatusCode() == HttpStatus.UNPROCESSABLE_ENTITY).findFirst().orElseThrow();
        assertThat(failed.getBody().get("code")).isEqualTo("TRE-4221");
        assertThat(String.valueOf(failed.getBody().get("details"))).contains("LIMIT_EXCEEDED");

        BigDecimal limit = one("SELECT limit_amount FROM limit_line WHERE ref_key = 'SPOT'");
        assertThat(used("SPOT")).isEqualByComparingTo(spotUsed.add(usdEq)).isLessThanOrEqualTo(limit);
        assertThat(count("SELECT count(*) FROM deal WHERE deal_no IN (?, ?) AND status = 'ACTIVE'", a, b)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM deal WHERE deal_no IN (?, ?) AND status = 'PENDING_REVIEW'", a, b)).isEqualTo(1);
    }

    @Test
    void makerCannotApproveOwnDeal() {
        String no = smallJpm("1600");
        ResponseEntity<Map> r = post(maker, "/deals/" + no + "/approve", null);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(r.getBody().get("code")).isEqualTo("TRE-4031");
        assertThat(jdbc.queryForObject("SELECT status FROM deal WHERE deal_no = ?", String.class, no))
                .isEqualTo("PENDING_REVIEW");
    }

    @Test
    void approveWithoutApprovePermissionIs403() {
        String no = smallJpm("1700");
        ResponseEntity<Map> r = approve(operator, no);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(jdbc.queryForObject("SELECT status FROM deal WHERE deal_no = ?", String.class, no))
                .isEqualTo("PENDING_REVIEW");
    }

    @Test
    void unknownDealIs404() {
        assertThat(approve(checker, "FX-2026-999999").getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void relayPublishesDealBookedToKafka() throws Exception {
        String no = smallJpm("1800");
        assertThat(approve(checker, no).getStatusCode()).isEqualTo(HttpStatus.OK);

        Properties p = new Properties();
        p.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        p.put(ConsumerConfig.GROUP_ID_CONFIG, "deal-booking-it-" + UUID.randomUUID());
        p.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        p.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        p.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        try (KafkaConsumer<String, String> c = new KafkaConsumer<>(p)) {
            c.subscribe(List.of("bankace.treasury.deal.v1"));
            long deadline = System.currentTimeMillis() + 10_000;
            ConsumerRecord<String, String> found = null;
            while (found == null && System.currentTimeMillis() < deadline) {
                for (ConsumerRecord<String, String> rec : c.poll(Duration.ofMillis(500))) {
                    Header h = rec.headers().lastHeader("eventType");
                    if (no.equals(rec.key()) && h != null && "DealBooked".equals(new String(h.value()))) {
                        found = rec;
                    }
                }
            }
            assertThat(found).as("10s 内收到 DealBooked key=" + no).isNotNull();
            JsonNode v = new ObjectMapper().readTree(found.value());
            assertThat(v.path("eventType").asText()).isEqualTo("DealBooked");
            assertThat(v.path("aggregateId").asText()).isEqualTo(no);
            assertThat(v.path("payload").path("mt300Ref").asText()).isEqualTo("MT300-" + no);
            assertThat(v.path("payload").path("journalLines").asInt()).isEqualTo(5);
        }
    }
}
