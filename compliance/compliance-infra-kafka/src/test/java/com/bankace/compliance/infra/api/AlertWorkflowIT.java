package com.bankace.compliance.infra.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

@SuppressWarnings({"rawtypes", "unchecked"})
class AlertWorkflowIT extends AbstractApiIT {

    private void assertError(ResponseEntity<Map> r, HttpStatus status, String code) {
        assertThat(r.getStatusCode()).as(String.valueOf(r.getBody())).isEqualTo(status);
        assertThat(r.getBody().get("code")).isEqualTo(code);
    }

    @Test
    void acceptThenCloseHappyPath() {
        String no = newAlert();
        ResponseEntity<Map> a = post(zhaomin, "/alerts/" + no + "/accept", null);
        assertThat(a.getStatusCode()).as(String.valueOf(a.getBody())).isEqualTo(HttpStatus.OK);
        assertThat(a.getBody().get("status")).isEqualTo("IN_PROGRESS");
        assertThat(post(zhaomin, "/alerts/" + no + "/notes", Map.of("comment", "已联系客户")).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        ResponseEntity<Map> c = post(zhaomin, "/alerts/" + no + "/close",
                Map.of("disposition", "EXPLAINED", "comment", "贸易背景真实"));
        assertThat(c.getStatusCode()).as(String.valueOf(c.getBody())).isEqualTo(HttpStatus.OK);
        assertThat(c.getBody().get("status")).isEqualTo("CLOSED");
        assertThat(c.getBody().get("disposition")).isEqualTo("EXPLAINED");

        Map d = get(viewer, "/alerts/" + no).getBody();
        assertThat(d.get("status")).isEqualTo("CLOSED");
        List<Map> acts = (List<Map>) d.get("actions");
        assertThat(acts.stream().map(m -> m.get("action"))).containsExactly("CREATE", "ACCEPT", "NOTE", "CLOSE");
        Map accept = acts.get(1);
        assertThat(accept.get("role")).isEqualTo("COMPLIANCE_OFFICER");
        assertThat(accept.get("actorName")).isEqualTo(ZHAOMIN_NAME);
        assertThat(acts.get(2).get("actorName")).isEqualTo(ZHAOMIN_NAME);
        assertThat(acts.get(3).get("actorName")).isEqualTo(ZHAOMIN_NAME);
        assertThat(d.get("assigneeName")).isEqualTo(ZHAOMIN_NAME);
        assertThat((List<Map>) d.get("txns")).hasSize(1);
    }

    @Test
    void blankDisplayNameFallsBackToUsername() {
        String no = newAlert();
        assertThat(post(noName, "/alerts/" + no + "/accept", null).getStatusCode()).isEqualTo(HttpStatus.OK);
        Map d = get(viewer, "/alerts/" + no).getBody();
        assertThat(d.get("assigneeName")).isEqualTo("noname");
        List<Map> acts = (List<Map>) d.get("actions");
        assertThat(acts.get(1).get("actorName")).isEqualTo("noname");
    }

    @Test
    void escalateFromInProgress() {
        String no = newAlert();
        post(zhaomin, "/alerts/" + no + "/accept", null);
        ResponseEntity<Map> e = post(zhaomin, "/alerts/" + no + "/escalate", Map.of("comment", "疑似拆分，上报"));
        assertThat(e.getStatusCode()).as(String.valueOf(e.getBody())).isEqualTo(HttpStatus.OK);
        assertThat(e.getBody().get("status")).isEqualTo("ESCALATED");
        assertThat(status(no)).isEqualTo("ESCALATED");
    }

    @Test
    void illegalTransitionsAre409() {
        String open = newAlert();
        assertError(post(zhaomin, "/alerts/" + open + "/close", Map.of("disposition", "EXPLAINED", "comment", "x")),
                HttpStatus.CONFLICT, "CMP-4091");
        assertError(post(zhaomin, "/alerts/" + open + "/escalate", Map.of("comment", "x")),
                HttpStatus.CONFLICT, "CMP-4091");

        String closed = newAlert();
        post(zhaomin, "/alerts/" + closed + "/accept", null);
        post(zhaomin, "/alerts/" + closed + "/close", Map.of("disposition", "FALSE_POSITIVE", "comment", "误报"));
        assertError(post(zhaomin, "/alerts/" + closed + "/accept", null), HttpStatus.CONFLICT, "CMP-4091");
        assertError(post(zhaomin, "/alerts/" + closed + "/notes", Map.of("comment", "x")),
                HttpStatus.CONFLICT, "CMP-4091");

        String esc = newAlert();
        post(zhaomin, "/alerts/" + esc + "/accept", null);
        post(zhaomin, "/alerts/" + esc + "/escalate", Map.of("comment", "上报"));
        assertError(post(zhaomin, "/alerts/" + esc + "/close", Map.of("disposition", "EXPLAINED", "comment", "x")),
                HttpStatus.CONFLICT, "CMP-4091");
        assertThat(status(esc)).isEqualTo("ESCALATED");
    }

    @Test
    void onlyAssigneeOrAdminCanClose() {
        String no = newAlert();
        post(zhaomin, "/alerts/" + no + "/accept", null);
        Map body = Map.of("disposition", "NO_FURTHER_ACTION", "comment", "无需跟进");
        assertError(post(other, "/alerts/" + no + "/close", body), HttpStatus.FORBIDDEN, "CMP-4031");
        assertError(post(other, "/alerts/" + no + "/notes", Map.of("comment", "x")), HttpStatus.FORBIDDEN, "CMP-4031");
        assertError(post(other, "/alerts/" + no + "/escalate", Map.of("comment", "x")), HttpStatus.FORBIDDEN,
                "CMP-4031");
        assertThat(status(no)).isEqualTo("IN_PROGRESS");

        ResponseEntity<Map> r = post(admin, "/alerts/" + no + "/close", body);
        assertThat(r.getStatusCode()).as(String.valueOf(r.getBody())).isEqualTo(HttpStatus.OK);
        assertThat(status(no)).isEqualTo("CLOSED");
    }

    @Test
    void noteOnOpenAlertSkipsAssigneeCheck() {
        String no = newAlert();
        assertThat(post(other, "/alerts/" + no + "/notes", Map.of("comment", "先看一下")).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(status(no)).isEqualTo("OPEN");
    }

    @Test
    void permissionLevelsAreEnforced() {
        String no = newAlert();
        assertThat(post(viewer, "/alerts/" + no + "/accept", null).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        post(operator, "/alerts/" + no + "/accept", null);
        assertThat(post(operator, "/alerts/" + no + "/close", Map.of("disposition", "EXPLAINED", "comment", "x"))
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(post(operator, "/alerts/" + no + "/escalate", Map.of("comment", "x")).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void closeRequiresDispositionAndComment() {
        String no = newAlert();
        post(zhaomin, "/alerts/" + no + "/accept", null);
        assertError(post(zhaomin, "/alerts/" + no + "/close", Map.of("comment", "x")), HttpStatus.BAD_REQUEST,
                "COM-4000");
        assertError(post(zhaomin, "/alerts/" + no + "/close", Map.of("disposition", "EXPLAINED")),
                HttpStatus.BAD_REQUEST, "COM-4000");
        assertError(post(zhaomin, "/alerts/" + no + "/close", Map.of("disposition", "EXPLAINED", "comment", " ")),
                HttpStatus.BAD_REQUEST, "COM-4000");
        assertError(post(zhaomin, "/alerts/" + no + "/close", Map.of("disposition", "BOGUS", "comment", "x")),
                HttpStatus.BAD_REQUEST, "COM-4000");
        assertError(post(zhaomin, "/alerts/" + no + "/notes", Map.of()), HttpStatus.BAD_REQUEST, "COM-4000");
        assertError(post(zhaomin, "/alerts/" + no + "/escalate", Map.of()), HttpStatus.BAD_REQUEST, "COM-4000");
        assertThat(status(no)).isEqualTo("IN_PROGRESS");
    }

    @Test
    void unknownAlertIs404() {
        assertError(get(viewer, "/alerts/ALT-NOPE"), HttpStatus.NOT_FOUND, "CMP-4041");
        assertError(post(zhaomin, "/alerts/ALT-NOPE/accept", null), HttpStatus.NOT_FOUND, "CMP-4041");
    }

    @Test
    void concurrentAcceptOnlyOneWins() throws Exception {
        String no = newAlert();
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<ResponseEntity<Map>> t1 = () -> {
                go.await();
                return post(zhaomin, "/alerts/" + no + "/accept", null);
            };
            Callable<ResponseEntity<Map>> t2 = () -> {
                go.await();
                return post(other, "/alerts/" + no + "/accept", null);
            };
            Future<ResponseEntity<Map>> f1 = pool.submit(t1);
            Future<ResponseEntity<Map>> f2 = pool.submit(t2);
            go.countDown();
            List<HttpStatus> codes = List.of(HttpStatus.valueOf(f1.get().getStatusCode().value()),
                    HttpStatus.valueOf(f2.get().getStatusCode().value()));
            assertThat(codes).containsExactlyInAnyOrder(HttpStatus.OK, HttpStatus.CONFLICT);
            assertThat(jdbc.queryForObject("select count(*) from compliance.alert_action where action = 'ACCEPT' and alert_id = "
                    + "(select id from compliance.alert where alert_no = ?)", Long.class, no)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }
}
