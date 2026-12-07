package com.bankace.compliance.infra.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

@SuppressWarnings({"rawtypes", "unchecked"})
class ComplianceQueryIT extends AbstractApiIT {

    private List<Object> alertNos(String url) {
        return ((List<Map>) getList(viewer, url).getBody()).stream().map(m -> m.get("alertNo")).toList();
    }

    @Test
    void alertsFilterByStatusRuleSubject() {
        String subject = unique();
        String a1 = newAlert(subject, "R-LARGE", "1100000");
        String a2 = newAlert(subject, "R-STRUCT", "300000");
        post(zhaomin, "/alerts/" + a2 + "/accept", null);

        List<Map> bySubject = getList(viewer, "/alerts?subject=" + subject).getBody();
        assertThat(bySubject).hasSize(2);
        assertThat(bySubject.get(0).keySet()).contains("alertNo", "ruleCode", "subjectCode", "severity", "status",
                "totalUsdAmount", "txnCount", "assigneeName", "createdAt", "updatedAt");

        assertThat(alertNos("/alerts?subject=" + subject + "&status=OPEN")).containsExactly(a1);
        assertThat(alertNos("/alerts?subject=" + subject + "&status=IN_PROGRESS")).containsExactly(a2);
        assertThat(alertNos("/alerts?subject=" + subject + "&rule=R-STRUCT")).containsExactly(a2);
        assertThat(alertNos("/alerts?subject=" + subject + "&rule=R-FREQ")).isEmpty();
        assertThat(((Map) getList(viewer, "/alerts?subject=" + subject + "&rule=R-STRUCT").getBody().get(0))
                .get("assigneeName")).isEqualTo(ZHAOMIN_NAME);
        // sourceRef：挂有该流水的告警
        assertThat(alertNos("/alerts?sourceRef=SRC-" + a1)).containsExactly(a1);
        assertThat(alertNos("/alerts?sourceRef=SRC-NOPE")).isEmpty();
        // 分页
        assertThat(alertNos("/alerts?subject=" + subject + "&size=1&page=1")).hasSize(1);
        assertThat(alertNos("/alerts?subject=" + subject + "&size=1&page=2")).isEmpty();
    }

    @Test
    void pagingBoundsAre400() {
        for (String q : List.of("/alerts?size=201", "/alerts?size=0", "/alerts?page=-1", "/alerts?status=BOGUS",
                "/monitored-transactions?size=201")) {
            var r = get(viewer, q);
            assertThat(r.getStatusCode()).as(q).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(r.getBody().get("code")).as(q).isEqualTo("COM-4000");
        }
        assertThat(getList(viewer, "/alerts?size=200").getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void monitoredTxnShowsHits() {
        String subject = unique();
        String dealNo = "FX-API-" + UUID.randomUUID().toString().substring(0, 10);
        sendLargeDeal(subject, dealNo);
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                assertThat(getList(viewer, "/monitored-transactions?subject=" + subject).getBody()).hasSize(1));

        Map t = (Map) getList(viewer, "/monitored-transactions?sourceRef=" + dealNo).getBody().get(0);
        assertThat(t.get("sourceRef")).isEqualTo(dealNo);
        assertThat(t.get("subjectCode")).isEqualTo(subject);
        assertThat(t.get("pair")).isEqualTo("EUR/USD");
        assertThat(t.get("side")).isEqualTo("BUY");
        assertThat(new BigDecimal(String.valueOf(t.get("usdAmount")))).isEqualByComparingTo("1085000");
        assertThat(t.keySet()).contains("tradeDate", "notional", "receivedAt");
        assertThat((List<String>) t.get("hits")).containsExactlyInAnyOrder("R-LARGE", "R-ROUND");

        // 由流水反查告警
        List<Map> alerts = getList(viewer, "/alerts?sourceRef=" + dealNo).getBody();
        assertThat(alerts).hasSize(1);
        assertThat(alerts.get(0).get("ruleCode")).isEqualTo("R-LARGE");
    }

    @Test
    void traderHasNoComplianceAccess() {
        assertThat(get(trader, "/alerts").getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(get(trader, "/monitored-transactions").getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(get(trader, "/rules").getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(get(null, "/alerts").getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}
