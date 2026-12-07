package com.bankace.compliance.infra.web;

import com.bankace.common.event.EventEnvelope;
import com.bankace.compliance.AbstractComplianceIT;
import com.bankace.compliance.application.IngestDealUseCase;
import com.bankace.contracts.treasury.DealBooked;
import com.bankace.contracts.treasury.DealEventTypes;
import com.bankace.contracts.treasury.DealSide;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

/** API 测试公共设施：令牌、HTTP 调用、直接 SQL 造告警数据（每次唯一主体，互不干扰）。 */
@SuppressWarnings({"rawtypes", "unchecked"})
abstract class AbstractApiIT extends AbstractComplianceIT {
    @Autowired protected TestRestTemplate rest;
    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected IngestDealUseCase ingest;

    /** 显示名（name claim）与用户名不同，用于验证审计留痕取显示名。 */
    protected static final String ZHAOMIN_NAME = "赵敏";
    protected final String zhaomin = JWT.mint(Map.of("sub", "U-1005", "username", "zhaomin", "name", ZHAOMIN_NAME,
            "roles", List.of("COMPLIANCE_OFFICER"), "perms", Map.of("COMPLIANCE", "APPROVE")));
    /** name claim 为空白：审计留痕回退 username。 */
    protected final String noName = JWT.mint(Map.of("sub", "U-1007", "username", "noname", "name", " ",
            "roles", List.of("COMPLIANCE_OFFICER"), "perms", Map.of("COMPLIANCE", "APPROVE")));
    protected final String other = JWT.token("U-1099", "otherofficer", List.of("COMPLIANCE_OFFICER"),
            Map.of("COMPLIANCE", "APPROVE"));
    protected final String admin = JWT.token("U-1006", "admin", List.of("SYS_ADMIN"), Map.of("COMPLIANCE", "ADMIN"));
    protected final String viewer = JWT.token("U-1100", "viewer", List.of("AUDITOR"), Map.of("COMPLIANCE", "VIEW"));
    protected final String operator = JWT.token("U-1101", "operator", List.of("COMPLIANCE_OFFICER"),
            Map.of("COMPLIANCE", "OPERATE"));
    protected final String trader = JWT.token("U-1002", "trader", List.of("TRADER"), Map.of("TREASURY", "APPROVE"));

    protected static String unique() {
        return "API_" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    protected ResponseEntity<Map> call(String token, HttpMethod m, String url, Object body) {
        HttpHeaders h = new HttpHeaders();
        if (token != null) h.setBearerAuth(token);
        return rest.exchange(url, m, new HttpEntity<>(body, h), Map.class);
    }

    protected ResponseEntity<Map> get(String token, String url) {
        return call(token, HttpMethod.GET, url, null);
    }

    protected ResponseEntity<Map> post(String token, String url, Object body) {
        return call(token, HttpMethod.POST, url, body);
    }

    protected ResponseEntity<List> getList(String token, String url) {
        HttpHeaders h = new HttpHeaders();
        if (token != null) h.setBearerAuth(token);
        return rest.exchange(url, HttpMethod.GET, new HttpEntity<>(h), List.class);
    }

    /**
     * 入账一笔 DealBooked（1,085,000 USD，EUR/USD BUY，tradeDate 2026-12-07）。本模块不起 Kafka：直接调用入账用例
     * （与 Kafka 监听器调用的是同一入口；经 Kafka 的端到端路径由 compliance-infra-kafka 的 MonitoringIT 覆盖）。
     */
    protected void sendLargeDeal(String subject, String dealNo) {
        DealBooked d = new DealBooked(dealNo, "SPOT", DealSide.BUY, "EUR/USD", new BigDecimal("1000000"),
                new BigDecimal("1.0850"), new BigDecimal("1085000"), new BigDecimal("100.00"),
                new BigDecimal("1085000"), subject, LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 9), "FX-BOOK",
                null, "U-maker", "U-checker", Instant.parse("2026-12-07T06:00:00Z"), 4, "MT300-IT");
        ingest.ingest(new EventEnvelope<>(UUID.randomUUID(), DealEventTypes.BOOKED, 1, "Deal", dealNo, Instant.now(),
                "service-treasury", null, d));
    }

    protected long insertTxn(String sourceRef, String subject, String usd) {
        return jdbc.queryForObject("insert into compliance.monitored_txn (source_ref, source_type, subject_code, trade_date, "
                + "side, pair, notional, notional_ccy, usd_amount) values (?, 'FX_DEAL', ?, date '2026-12-07', "
                + "'BUY', 'EUR/USD', ?::numeric, 'EUR', ?::numeric) returning id", Long.class,
                sourceRef, subject, usd, usd);
    }

    /** 造一条 OPEN 告警（挂一笔流水，带 CREATE 轨迹），返回 alertNo；挂的流水 sourceRef = "SRC-" + alertNo。 */
    protected String newAlert(String subject, String rule, String usd) {
        String alertNo = "ALT-IT-" + UUID.randomUUID().toString().substring(0, 10);
        long txn = insertTxn("SRC-" + alertNo, subject, usd);
        long id = jdbc.queryForObject("insert into compliance.alert (alert_no, rule_code, subject_code, severity, status, "
                + "total_usd_amount, txn_count) values (?, ?, ?, 'MEDIUM', 'OPEN', ?::numeric, 1) returning id",
                Long.class, alertNo, rule, subject, usd);
        jdbc.update("insert into compliance.alert_txn (alert_id, txn_id) values (?, ?)", id, txn);
        jdbc.update("insert into compliance.alert_action (alert_id, action, actor_id, actor_name, role, comment) "
                + "values (?, 'CREATE', 'system', 'system', 'SYSTEM', 'seed')", id);
        return alertNo;
    }

    protected String newAlert() {
        return newAlert(unique(), "R-LARGE", "1085000");
    }

    protected String status(String alertNo) {
        return jdbc.queryForObject("select status from compliance.alert where alert_no = ?", String.class, alertNo);
    }
}
