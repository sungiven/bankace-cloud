package com.bankace.compliance;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.compliance.infra.persistence.MonitoringRuleEntity;
import com.bankace.compliance.infra.persistence.MonitoringRuleJpaRepository;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

class SchemaAndSeedIT extends AbstractComplianceIT {
    @Autowired MonitoringRuleJpaRepository rules;
    @Autowired JdbcTemplate jdbc;
    @Autowired TestRestTemplate rest;

    @Test
    void contextStartsAndMigrationsApply() {
        for (String t : new String[]{"monitored_txn", "monitoring_rule", "rule_hit", "alert", "alert_txn",
                "alert_action", "processed_event"}) {
            assertThat(jdbc.queryForObject("select count(*) from compliance." + t, Long.class)).isNotNull();
        }
        // compliance 不发布领域事件（bankace.outbox.enabled=false），按模块迁移后不再建 outbox_event
        assertThat(jdbc.queryForObject("select to_regclass('compliance.outbox_event') is null", Boolean.class)).isTrue();
        // 容器为整个测试 JVM 共享，其它 IT 可能已消耗序列：只断言序列存在且递增
        long first = jdbc.queryForObject("select nextval('compliance.alert_no_seq')", Long.class);
        assertThat(first).isPositive();
        assertThat(jdbc.queryForObject("select nextval('compliance.alert_no_seq')", Long.class)).isEqualTo(first + 1);
    }

    @Test
    void fourRulesSeededWithExactParams() {
        assertThat(rules.count()).isEqualTo(4);
        check("R-LARGE", "ALERT", "MEDIUM", Map.of("threshold", 1000000));
        check("R-STRUCT", "ALERT", "HIGH", Map.of("lower", 950000, "upper", 1000000, "windowDays", 7, "minCount", 3));
        check("R-FREQ", "ALERT", "MEDIUM", Map.of("minCount", 20));
        check("R-ROUND", "RECORD_ONLY", "LOW", Map.of("multiple", 100000));
    }

    private void check(String code, String action, String severity, Map<String, Integer> params) {
        MonitoringRuleEntity r = rules.findById(code).orElseThrow();
        assertThat(r.getAction()).isEqualTo(action);
        assertThat(r.getSeverity()).isEqualTo(severity);
        assertThat(r.isEnabled()).isTrue();
        assertThat(r.getParams()).hasSameSizeAs(params);
        params.forEach((k, v) -> assertThat(new BigDecimal(r.getParams().get(k).toString()))
                .isEqualByComparingTo(BigDecimal.valueOf(v)));
    }

    @Test
    void actuatorHealthIsPublicAndApiRequiresToken() {
        assertThat(rest.getForEntity("/actuator/health", String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(rest.getForEntity("/rules", String.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}
