package com.bankace.compliance.infra.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

@SuppressWarnings({"rawtypes", "unchecked"})
class RuleApiIT extends AbstractApiIT {

    private Map rule(String code) {
        List<Map> all = getList(viewer, "/rules").getBody();
        return all.stream().filter(r -> code.equals(r.get("code"))).findFirst().orElseThrow();
    }

    private BigDecimal threshold() {
        return new BigDecimal(String.valueOf(((Map) rule("R-LARGE").get("params")).get("threshold")));
    }

    private long txnCount(String subject) {
        return jdbc.queryForObject("select count(*) from compliance.monitored_txn where subject_code = ?", Long.class, subject);
    }

    @Test
    void listRulesShowsSeed() {
        List<Map> all = getList(viewer, "/rules").getBody();
        assertThat(all).extracting(r -> r.get("code")).contains("R-LARGE", "R-STRUCT", "R-FREQ", "R-ROUND");
        Map large = rule("R-LARGE");
        assertThat(large.keySet()).contains("name", "category", "action", "severity", "enabled", "params",
                "updatedBy", "updatedAt", "version");
        assertThat(((Map) large.get("params")).keySet()).containsExactly("threshold");
    }

    @Test
    void updateThresholdAppliesToNextEvent() {
        Map original = (Map) rule("R-LARGE").get("params");
        boolean enabled = (Boolean) rule("R-LARGE").get("enabled");
        try {
            ResponseEntity<Map> r = call(zhaomin, HttpMethod.PUT, "/rules/R-LARGE",
                    Map.of("enabled", true, "params", Map.of("threshold", 2000000)));
            assertThat(r.getStatusCode()).as(String.valueOf(r.getBody())).isEqualTo(HttpStatus.OK);
            assertThat(r.getBody().get("updatedBy")).isEqualTo(ZHAOMIN_NAME);
            assertThat(threshold()).isEqualByComparingTo("2000000");

            String subject = unique();
            sendLargeDeal(subject, "FX-RULE-" + UUID.randomUUID().toString().substring(0, 10));
            await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> assertThat(txnCount(subject)).isEqualTo(1));
            assertThat(jdbc.queryForObject("select count(*) from compliance.alert where subject_code = ?", Long.class, subject))
                    .isZero();
        } finally {
            call(zhaomin, HttpMethod.PUT, "/rules/R-LARGE", Map.of("enabled", enabled, "params", original));
        }
        assertThat(threshold()).isEqualByComparingTo(new BigDecimal(String.valueOf(original.get("threshold"))));
    }

    @Test
    void invalidParamsAre400Cmp4001() {
        for (Map<String, Object> params : List.<Map<String, Object>>of(Map.of("threshold", -1),
                Map.of("limit", 5), Map.of("threshold", "abc"))) {
            ResponseEntity<Map> r = call(zhaomin, HttpMethod.PUT, "/rules/R-LARGE",
                    Map.of("enabled", true, "params", params));
            assertThat(r.getStatusCode()).as(String.valueOf(params)).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(r.getBody().get("code")).isEqualTo("CMP-4001");
        }
        ResponseEntity<Map> missing = call(zhaomin, HttpMethod.PUT, "/rules/R-LARGE", Map.of("enabled", true));
        assertThat(missing.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(missing.getBody().get("code")).isEqualTo("COM-4000");
    }

    @Test
    void unknownRuleIs404() {
        ResponseEntity<Map> r = call(zhaomin, HttpMethod.PUT, "/rules/R-NOPE",
                Map.of("enabled", true, "params", Map.of("threshold", 1)));
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(r.getBody().get("code")).isEqualTo("CMP-4042");
    }

    @Test
    void viewCannotUpdate() {
        ResponseEntity<Map> r = call(viewer, HttpMethod.PUT, "/rules/R-LARGE",
                Map.of("enabled", false, "params", Map.of("threshold", 1000000)));
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    // ---- 裁决 AA：变更历史 + 版本校验 ----

    private long version(String code) {
        return ((Number) rule(code).get("version")).longValue();
    }

    @Test
    void updateRecordsChangeHistoryNewestFirst() {
        Map before = rule("R-ROUND");
        Map originalParams = (Map) before.get("params");
        boolean originalEnabled = (Boolean) before.get("enabled");
        int before0 = getList(viewer, "/rules/R-ROUND/changes").getBody().size();
        try {
            ResponseEntity<Map> r1 = call(zhaomin, HttpMethod.PUT, "/rules/R-ROUND",
                    Map.of("enabled", false, "params", Map.of("multiple", 50000)));
            assertThat(r1.getStatusCode()).as(String.valueOf(r1.getBody())).isEqualTo(HttpStatus.OK);
            ResponseEntity<Map> r2 = call(admin, HttpMethod.PUT, "/rules/R-ROUND",
                    Map.of("enabled", true, "params", Map.of("multiple", 10000)));
            assertThat(r2.getStatusCode()).as(String.valueOf(r2.getBody())).isEqualTo(HttpStatus.OK);

            ResponseEntity<List> h = getList(viewer, "/rules/R-ROUND/changes");
            assertThat(h.getStatusCode()).isEqualTo(HttpStatus.OK);
            List<Map> list = h.getBody();
            assertThat(list).hasSize(before0 + 2);
            Map newest = list.get(0);
            Map older = list.get(1);
            // 最新在前：admin 的第二次修改
            assertThat(newest.get("actorId")).isEqualTo("U-1006");
            assertThat(newest.get("oldEnabled")).isEqualTo(false);
            assertThat(newest.get("newEnabled")).isEqualTo(true);
            assertThat(new BigDecimal(String.valueOf(((Map) newest.get("oldParams")).get("multiple"))))
                    .isEqualByComparingTo("50000");
            assertThat(new BigDecimal(String.valueOf(((Map) newest.get("newParams")).get("multiple"))))
                    .isEqualByComparingTo("10000");
            // zhaomin 的第一次修改：旧值为原始配置，留痕显示名
            assertThat(older.get("ruleCode")).isEqualTo("R-ROUND");
            assertThat(older.get("actorId")).isEqualTo("U-1005");
            assertThat(older.get("actorName")).isEqualTo(ZHAOMIN_NAME);
            assertThat(older.get("oldEnabled")).isEqualTo(originalEnabled);
            assertThat(new BigDecimal(String.valueOf(((Map) older.get("oldParams")).get("multiple"))))
                    .isEqualByComparingTo(new BigDecimal(String.valueOf(originalParams.get("multiple"))));
            assertThat(older.get("newEnabled")).isEqualTo(false);
            assertThat(new BigDecimal(String.valueOf(((Map) older.get("newParams")).get("multiple"))))
                    .isEqualByComparingTo("50000");
            assertThat(older.get("at")).isNotNull();
        } finally {
            call(zhaomin, HttpMethod.PUT, "/rules/R-ROUND", Map.of("enabled", originalEnabled, "params", originalParams));
        }
    }

    @Test
    void rejectedUpdateWritesNoHistory() {
        int n = getList(viewer, "/rules/R-FREQ/changes").getBody().size();
        call(zhaomin, HttpMethod.PUT, "/rules/R-FREQ", Map.of("enabled", true, "params", Map.of("minCount", 0)));
        assertThat(getList(viewer, "/rules/R-FREQ/changes").getBody()).hasSize(n);
    }

    @Test
    void staleVersionIs409Cmp4092() {
        Map before = rule("R-FREQ");
        Map originalParams = (Map) before.get("params");
        boolean originalEnabled = (Boolean) before.get("enabled");
        long v = version("R-FREQ");
        try {
            ResponseEntity<Map> ok = call(zhaomin, HttpMethod.PUT, "/rules/R-FREQ",
                    Map.of("enabled", originalEnabled, "params", Map.of("minCount", 25), "version", v));
            assertThat(ok.getStatusCode()).as(String.valueOf(ok.getBody())).isEqualTo(HttpStatus.OK);
            assertThat(((Number) ok.getBody().get("version")).longValue()).isEqualTo(v + 1);
            int n = getList(viewer, "/rules/R-FREQ/changes").getBody().size();

            // 他人基于旧版本 v 再提交 → 409，且不落历史、不改配置
            ResponseEntity<Map> stale = call(other, HttpMethod.PUT, "/rules/R-FREQ",
                    Map.of("enabled", originalEnabled, "params", Map.of("minCount", 30), "version", v));
            assertThat(stale.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(stale.getBody().get("code")).isEqualTo("CMP-4092");
            assertThat(new BigDecimal(String.valueOf(((Map) rule("R-FREQ").get("params")).get("minCount"))))
                    .isEqualByComparingTo("25");
            assertThat(getList(viewer, "/rules/R-FREQ/changes").getBody()).hasSize(n);
        } finally {
            call(zhaomin, HttpMethod.PUT, "/rules/R-FREQ", Map.of("enabled", originalEnabled, "params", originalParams));
        }
    }

    @Test
    void changesOfUnknownRuleIs404AndRequiresView() {
        ResponseEntity<Map> r = get(viewer, "/rules/R-NOPE/changes");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(r.getBody().get("code")).isEqualTo("CMP-4042");
        assertThat(get(trader, "/rules/R-LARGE/changes").getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }
}
