package com.bankace.compliance.api;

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
        return jdbc.queryForObject("select count(*) from monitored_txn where subject_code = ?", Long.class, subject);
    }

    @Test
    void listRulesShowsSeed() {
        List<Map> all = getList(viewer, "/rules").getBody();
        assertThat(all).extracting(r -> r.get("code")).contains("R-LARGE", "R-STRUCT", "R-FREQ", "R-ROUND");
        Map large = rule("R-LARGE");
        assertThat(large.keySet()).contains("name", "category", "action", "severity", "enabled", "params",
                "updatedBy", "updatedAt");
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
            assertThat(jdbc.queryForObject("select count(*) from alert where subject_code = ?", Long.class, subject))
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
}
