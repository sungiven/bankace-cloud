package com.bankace.compliance.infra.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.bankace.common.event.EventEnvelope;
import com.bankace.common.event.EventJson;
import com.bankace.compliance.AbstractComplianceIT;
import com.bankace.compliance.infra.persistence.MonitoringRuleEntity;
import com.bankace.compliance.infra.persistence.MonitoringRuleJpaRepository;
import com.bankace.contracts.treasury.DealBooked;
import com.bankace.contracts.treasury.DealEventTypes;
import com.bankace.contracts.treasury.DealSide;
import com.bankace.contracts.treasury.DealSubmitted;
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
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.utils.Utils;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class MonitoringIT extends AbstractComplianceIT {

    private static final Duration WAIT = Duration.ofSeconds(20);
    private static final LocalDate TRADE_DATE = LocalDate.of(2026, 12, 7);

    @Autowired JdbcTemplate jdbc;
    @Autowired MonitoringRuleJpaRepository rules;

    // ---------------------------------------------------------------- helpers

    private static String subject() {
        return "IT_" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private static String dealNo() {
        return "FX-IT-" + UUID.randomUUID().toString().substring(0, 12);
    }

    private static DealBooked deal(String dealNo, String subject, String usd, String notional,
                                   LocalDate tradeDate, Instant approvedAt) {
        return new DealBooked(dealNo, "SPOT", DealSide.BUY, "EUR/USD",
                notional == null ? null : new BigDecimal(notional), new BigDecimal("1.0850"),
                usd == null ? null : new BigDecimal(usd), new BigDecimal("100.00"),
                usd == null ? null : new BigDecimal(usd), subject, tradeDate,
                (tradeDate == null ? LocalDate.of(2026, 11, 13) : tradeDate.plusDays(2)), "FX-BOOK", null,
                "U-maker", "U-checker", approvedAt == null ? Instant.parse("2026-12-07T06:00:00Z") : approvedAt,
                4, "MT300-IT");
    }

    private static String json(Object envelope) {
        try {
            return EventJson.mapper().writeValueAsString(envelope);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String bookedJson(UUID eventId, DealBooked d) {
        return json(new EventEnvelope<>(eventId, DealEventTypes.BOOKED, 1, "Deal", d.dealNo(), Instant.now(),
                "service-treasury", null, d));
    }

    private String sendBooked(String subject, String usd, String notional) {
        String no = dealNo();
        sendEnvelope(no, bookedJson(UUID.randomUUID(), deal(no, subject, usd, notional, TRADE_DATE, null)));
        return no;
    }

    private long txnCount(String subject) {
        return jdbc.queryForObject("select count(*) from compliance.monitored_txn where subject_code = ?", Long.class, subject);
    }

    private void awaitTxns(String subject, long n) {
        await().atMost(WAIT).untilAsserted(() -> assertThat(txnCount(subject)).isEqualTo(n));
    }

    private List<Map<String, Object>> alerts(String subject, String rule) {
        return jdbc.queryForList("select * from compliance.alert where subject_code = ? and rule_code = ? order by id",
                subject, rule);
    }

    private long hits(String sourceRef, String rule) {
        return jdbc.queryForObject("select count(*) from compliance.rule_hit h join compliance.monitored_txn t on t.id = h.txn_id "
                + "where t.source_ref = ? and h.rule_code = ?", Long.class, sourceRef, rule);
    }

    private List<String> attachedRefs(long alertId) {
        return jdbc.queryForList("select t.source_ref from compliance.alert_txn x join compliance.monitored_txn t on t.id = x.txn_id "
                + "where x.alert_id = ? order by t.id", String.class, alertId);
    }

    private List<String> actions(long alertId) {
        return jdbc.queryForList("select action from compliance.alert_action where alert_id = ? order by id", String.class,
                alertId);
    }

    private void updateParams(String code, Map<String, Object> params) {
        MonitoringRuleEntity r = rules.findById(code).orElseThrow();
        r.setParams(new HashMap<>(params));
        rules.save(r);
    }

    private void setEnabled(String code, boolean enabled) {
        MonitoringRuleEntity r = rules.findById(code).orElseThrow();
        r.setEnabled(enabled);
        rules.save(r);
    }

    private static int partitionOf(String key) {
        return Utils.toPositive(Utils.murmur2(key.getBytes(StandardCharsets.UTF_8))) % 3;
    }

    /** 选出 3 个分别落在分区 0、1、2 的 dealNo（Kafka 默认分区器）。 */
    private static List<String> dealNosOnDistinctPartitions() {
        String[] byPartition = new String[3];
        int found = 0;
        while (found < 3) {
            String no = dealNo();
            int p = partitionOf(no);
            if (byPartition[p] == null) {
                byPartition[p] = no;
                found++;
            }
        }
        return List.of(byPartition);
    }

    // ---------------------------------------------------------------- tests

    @Test
    void case1RaisesLargeAlertAndRoundRecord() {
        String subject = "CITI_FX_" + UUID.randomUUID().toString().substring(0, 6);
        String no = sendBooked(subject, "1085000", "1000000");
        awaitTxns(subject, 1);

        List<Map<String, Object>> large = alerts(subject, "R-LARGE");
        assertThat(large).hasSize(1);
        Map<String, Object> a = large.get(0);
        assertThat(a.get("status")).isEqualTo("OPEN");
        assertThat(a.get("severity")).isEqualTo("MEDIUM");
        assertThat((BigDecimal) a.get("total_usd_amount")).isEqualByComparingTo("1085000");
        assertThat(a.get("txn_count")).isEqualTo(1);
        assertThat((String) a.get("alert_no")).matches("ALT-2026-\\d+");
        long alertId = ((Number) a.get("id")).longValue();
        assertThat(attachedRefs(alertId)).containsExactly(no);
        assertThat(actions(alertId)).containsExactly("CREATE");

        assertThat(hits(no, "R-LARGE")).isEqualTo(1);
        assertThat(hits(no, "R-ROUND")).isEqualTo(1);
        assertThat(alerts(subject, "R-ROUND")).isEmpty();

        Map<String, Object> txn = jdbc.queryForMap("select * from compliance.monitored_txn where source_ref = ?", no);
        assertThat(txn.get("source_type")).isEqualTo("FX_DEAL");
        assertThat(txn.get("notional_ccy")).isEqualTo("EUR");
        assertThat(txn.get("trade_date").toString()).isEqualTo("2026-12-07");
    }

    @Test
    void duplicateEventIsProcessedOnce() {
        String subject = subject();
        String no = dealNo();
        String env = bookedJson(UUID.randomUUID(), deal(no, subject, "1085000", "1000000", TRADE_DATE, null));
        sendEnvelope(no, env);
        sendEnvelope(no, env);
        // 第三条同 key 的事件作为"前两条都已处理"的栅栏
        String fence = dealNo();
        sendEnvelope(no, bookedJson(UUID.randomUUID(), deal(fence, subject, "10", "10", TRADE_DATE, null)));
        awaitTxns(subject, 2);

        assertThat(jdbc.queryForObject("select count(*) from compliance.monitored_txn where source_ref = ?", Long.class, no))
                .isEqualTo(1);
        assertThat(alerts(subject, "R-LARGE")).hasSize(1);
        assertThat(hits(no, "R-LARGE")).isEqualTo(1);
        assertThat(hits(no, "R-ROUND")).isEqualTo(1);
    }

    @Test
    void structuringAcrossPartitionsRaisesExactlyOneAlert() throws Exception {
        String subject = subject();
        List<String> nos = dealNosOnDistinctPartitions();
        assertThat(nos.stream().map(MonitoringIT::partitionOf).distinct()).hasSize(3);

        List<CompletableFuture<?>> sends = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            String no = nos.get(i);
            sends.add(kafka.send(SOURCE_TOPIC, no, bookedJson(UUID.randomUUID(),
                    deal(no, subject, "960000.00", "960000.00", TRADE_DATE.minusDays(i), null))));
        }
        for (CompletableFuture<?> f : sends) f.get();
        awaitTxns(subject, 3);

        List<Map<String, Object>> struct = alerts(subject, "R-STRUCT");
        assertThat(struct).hasSize(1);
        assertThat(struct.get(0).get("txn_count")).isEqualTo(3);
        assertThat(struct.get(0).get("severity")).isEqualTo("HIGH");
        assertThat((BigDecimal) struct.get(0).get("total_usd_amount")).isEqualByComparingTo("2880000");
        long alertId = ((Number) struct.get(0).get("id")).longValue();
        assertThat(attachedRefs(alertId)).containsExactlyInAnyOrderElementsOf(nos);
        for (String no : nos) assertThat(hits(no, "R-STRUCT")).isEqualTo(1);

        String fourth = sendBooked(subject, "970000", "970000");
        awaitTxns(subject, 4);
        await().atMost(WAIT).untilAsserted(() ->
                assertThat(alerts(subject, "R-STRUCT").get(0).get("txn_count")).isEqualTo(4));
        assertThat(alerts(subject, "R-STRUCT")).hasSize(1);
        assertThat((BigDecimal) alerts(subject, "R-STRUCT").get(0).get("total_usd_amount"))
                .isEqualByComparingTo("3850000");
        assertThat(attachedRefs(alertId)).contains(fourth).hasSize(4);
        assertThat(actions(alertId)).containsExactly("CREATE", "ATTACH_TXN");

        // ---- closedAlertIsNotReusedAndOldTxnsNotReattached（沿用本主体的 4 笔）
        closedAlertIsNotReusedAndOldTxnsNotReattached(subject, alertId);
    }

    private void closedAlertIsNotReusedAndOldTxnsNotReattached(String subject, long closedId) {
        jdbc.update("update compliance.alert set status = 'CLOSED' where id = ?", closedId);
        String fifth = sendBooked(subject, "980000", "980000");
        awaitTxns(subject, 5);

        List<Map<String, Object>> struct = alerts(subject, "R-STRUCT");
        assertThat(struct).hasSize(2);
        Map<String, Object> fresh = struct.get(1);
        assertThat(fresh.get("status")).isEqualTo("OPEN");
        assertThat(fresh.get("txn_count")).isEqualTo(1);
        assertThat((BigDecimal) fresh.get("total_usd_amount")).isEqualByComparingTo("980000");
        assertThat(attachedRefs(((Number) fresh.get("id")).longValue())).containsExactly(fifth);
        assertThat(attachedRefs(closedId)).hasSize(4).doesNotContain(fifth);
        assertThat(struct.get(0).get("txn_count")).isEqualTo(4);
    }

    @Test
    void closedAlertIsNotReusedAndOldTxnsNotReattached() {
        String subject = subject();
        for (int i = 0; i < 4; i++) sendBooked(subject, "960000", "960000");
        awaitTxns(subject, 4);
        await().atMost(WAIT).untilAsserted(() -> assertThat(alerts(subject, "R-STRUCT")).hasSize(1));
        assertThat(alerts(subject, "R-STRUCT").get(0).get("txn_count")).isEqualTo(4);
        closedAlertIsNotReusedAndOldTxnsNotReattached(subject,
                ((Number) alerts(subject, "R-STRUCT").get(0).get("id")).longValue());
    }

    @Test
    void frequencyRuleCountsCurrentTxn() {
        String subject = subject();
        updateParams("R-FREQ", Map.of("minCount", 2));
        try {
            String first = sendBooked(subject, "1000", "1000");
            String second = sendBooked(subject, "2000", "2000");
            awaitTxns(subject, 2);
            List<Map<String, Object>> freq = alerts(subject, "R-FREQ");
            assertThat(freq).hasSize(1);
            // 新告警挂上触发窗口（同一 tradeDate）内的全部流水
            assertThat(freq.get(0).get("txn_count")).isEqualTo(2);
            assertThat((BigDecimal) freq.get(0).get("total_usd_amount")).isEqualByComparingTo("3000");
            assertThat(attachedRefs(((Number) freq.get(0).get("id")).longValue()))
                    .containsExactlyInAnyOrder(first, second);
            assertThat(hits(first, "R-FREQ")).isEqualTo(1);
            assertThat(hits(second, "R-FREQ")).isEqualTo(1);
        } finally {
            updateParams("R-FREQ", Map.of("minCount", 20));
        }
    }

    @Test
    void unknownEventTypeIsSkipped() {
        String subject = subject();
        String no = dealNo();
        UUID submittedId = UUID.randomUUID();
        DealSubmitted s = new DealSubmitted(no, "EUR/USD", DealSide.BUY, new BigDecimal("1000000"),
                new BigDecimal("1.0850"), subject, "U-maker");
        sendEnvelope(no, json(new EventEnvelope<>(submittedId, DealEventTypes.SUBMITTED, 1, "Deal", no,
                Instant.now(), "service-treasury", null, s)));
        // 同 key 随后的 DealBooked 正常处理 → 位点已越过 DealSubmitted
        sendEnvelope(no, bookedJson(UUID.randomUUID(), deal(no, subject, "500", "500", TRADE_DATE, null)));
        awaitTxns(subject, 1);
        assertThat(jdbc.queryForObject("select count(*) from compliance.processed_event where event_id = ?", Long.class,
                submittedId)).isZero();
    }

    @Test
    void invalidPayloadGoesToDlt() {
        // usdEquivalent 为空 / notional 为空、为 0、为负 → 非法事件，直接进死信、不写流水
        String subject = subject();
        List<String> nos = new ArrayList<>();
        String[][] cases = {{null, "1000000"}, {"1085000", null}, {"1085000", "0"}, {"1085000", "-1000000"}};
        for (String[] c : cases) {
            String no = dealNo();
            nos.add(no);
            sendEnvelope(no, bookedJson(UUID.randomUUID(), deal(no, subject, c[0], c[1], TRADE_DATE, null)));
        }

        List<String> seen = new ArrayList<>();
        Properties p = new Properties();
        p.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        p.put(ConsumerConfig.GROUP_ID_CONFIG, "dlt-reader-" + UUID.randomUUID());
        p.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        p.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        p.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        try (KafkaConsumer<String, String> c = new KafkaConsumer<>(p)) {
            c.subscribe(List.of(DLT_TOPIC));
            long deadline = System.currentTimeMillis() + WAIT.toMillis();
            while (!nos.stream().allMatch(no -> seen.stream().anyMatch(v -> v.contains(no)))
                    && System.currentTimeMillis() < deadline) {
                for (ConsumerRecord<String, String> r : c.poll(Duration.ofMillis(500))) seen.add(r.value());
            }
        }
        for (String no : nos) {
            assertThat(seen).as(no).anyMatch(v -> v.contains(no));
        }
        assertThat(txnCount(subject)).isZero();
    }

    @Test
    void disabledRuleDoesNotHit() {
        String subject = subject();
        setEnabled("R-LARGE", false);
        try {
            String no = sendBooked(subject, "1085000", "1000000");
            awaitTxns(subject, 1);
            assertThat(alerts(subject, "R-LARGE")).isEmpty();
            assertThat(hits(no, "R-LARGE")).isZero();
            assertThat(hits(no, "R-ROUND")).isEqualTo(1);
        } finally {
            setEnabled("R-LARGE", true);
        }
    }

    @Test
    void ruleWithCorruptParamsIsSkippedOthersStillRun() {
        String subject = subject();
        jdbc.update("update compliance.monitoring_rule set params = '{\"multiple\": -1}'::jsonb where code = 'R-ROUND'");
        try {
            String no = sendBooked(subject, "1085000", "1000000");
            awaitTxns(subject, 1);
            assertThat(alerts(subject, "R-LARGE")).hasSize(1);
            assertThat(hits(no, "R-ROUND")).isZero();
        } finally {
            jdbc.update("update compliance.monitoring_rule set params = '{\"multiple\": 100000}'::jsonb where code = 'R-ROUND'");
        }
    }

    @Test
    void legacyEventWithoutTradeDateUsesApprovedAt() {
        String subject = subject();
        String no = dealNo();
        sendEnvelope(no, bookedJson(UUID.randomUUID(),
                deal(no, subject, "500", "500", null, Instant.parse("2026-11-10T20:30:00Z"))));
        awaitTxns(subject, 1);
        assertThat(jdbc.queryForObject("select trade_date from compliance.monitored_txn where source_ref = ?",
                LocalDate.class, no)).isEqualTo(LocalDate.of(2026, 11, 11));
    }
}
