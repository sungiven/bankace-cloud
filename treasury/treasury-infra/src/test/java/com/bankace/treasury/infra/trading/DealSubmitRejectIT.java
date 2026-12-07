package com.bankace.treasury.infra.trading;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.contracts.treasury.DealRejectedEnvelope;
import com.bankace.contracts.treasury.DealSubmittedEnvelope;
import com.bankace.treasury.AbstractTreasuryIT;
import com.bankace.treasury.CommittedDealEvents;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

@SuppressWarnings({"rawtypes", "unchecked"})
class DealSubmitRejectIT extends AbstractTreasuryIT {
    @Autowired TestRestTemplate rest;
    @Autowired JdbcTemplate jdbc;
    @Autowired CommittedDealEvents events;

    final String maker = JWT.token("U-chenming", "chenming", List.of("TRADER"), Map.of("TREASURY", "APPROVE"));
    final String checker = JWT.token("U-liuyang", "liuyang", List.of("RISK_MANAGER"), Map.of("TREASURY", "APPROVE"));

    Map<String, Object> req(String notional, String spreadValue) {
        return new HashMap<>(Map.of("pair", "EUR/USD", "side", "BUY", "notional", notional,
                "spreadMethod", "PIPS", "spreadValue", spreadValue, "counterpartyCode", "JPM_LDN",
                "valueDate", "2026-11-13"));
    }

    ResponseEntity<Map> post(String token, String url, Object b) {
        HttpHeaders h = new HttpHeaders();
        if (token != null) h.setBearerAuth(token);
        return rest.exchange(url, HttpMethod.POST, new HttpEntity<>(b, h), Map.class);
    }

    Map quote(Map<String, Object> r) {
        ResponseEntity<Map> q = post(maker, "/quotes", r);
        assertThat(q.getBody().get("quoteId")).as(q.getBody().toString()).isNotNull();
        return q.getBody();
    }

    Map<String, Object> submitBody(Map quote, Map<String, Object> r, boolean ack, String reason) {
        Map<String, Object> b = new HashMap<>();
        b.put("quoteId", quote.get("quoteId"));
        b.put("request", r);
        b.put("clientRate", quote.get("clientRate"));
        b.put("book", "FX-SPOT");
        b.put("acknowledgeWarnings", ack);
        if (reason != null) b.put("deviationReason", reason);
        return b;
    }

    String newDeal() {
        Map<String, Object> r = req("1000", "2");
        ResponseEntity<Map> s = post(maker, "/deals", submitBody(quote(r), r, true, null));
        assertThat(s.getStatusCode()).as(s.getBody().toString()).isEqualTo(HttpStatus.CREATED);
        return (String) s.getBody().get("dealNo");
    }

    String detailCodes(ResponseEntity<Map> r) {
        return String.valueOf(r.getBody().get("details"));
    }

    @Test
    void submitCreatesPendingDealAuditAndEvent() {
        Map<String, Object> r = req("1000", "2");
        ResponseEntity<Map> s = post(maker, "/deals", submitBody(quote(r), r, true, null));
        assertThat(s.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String no = (String) s.getBody().get("dealNo");
        assertThat(no).matches("^FX-2026-\\d+$");
        assertThat(s.getBody().get("status")).isEqualTo("PENDING_REVIEW");
        assertThat(((List) s.getBody().get("audit"))).hasSize(1);
        assertThat(jdbc.queryForObject("select count(*) from treasury.deal_audit where deal_no=? and action='SUBMIT'",
                Integer.class, no)).isEqualTo(1);
        // 原断言 outbox_event 行（主题 bankace.treasury.deal.v1）：outbox 写入与主题/key 断言见 treasury-infra-kafka 的 OutboxBridgeIT
        assertThat(events.of(DealSubmittedEnvelope.class, no)).singleElement().satisfies(e -> {
            assertThat(e.eventType()).isEqualTo("DealSubmitted");
            assertThat(e.payload().dealNo()).isEqualTo(no);
            assertThat(e.payload().makerId()).isEqualTo("U-chenming");
        });
        assertThat(jdbc.queryForObject("select role from treasury.deal_audit where deal_no=? and action='SUBMIT'",
                String.class, no)).isEqualTo("TRADER");
        assertThat(jdbc.queryForObject("select maker_id from treasury.deal where deal_no=?", String.class, no))
                .isEqualTo("U-chenming");
    }

    @Test
    void dealEventCarriesRequestIdAsTraceId() {
        Map<String, Object> r = req("1050", "2");
        HttpHeaders h = new HttpHeaders();
        h.setBearerAuth(maker);
        h.set("X-Request-Id", "it-trace-42");
        ResponseEntity<Map> s = rest.exchange("/deals", HttpMethod.POST,
                new HttpEntity<>(submitBody(quote(r), r, true, null), h), Map.class);
        assertThat(s.getStatusCode()).as(String.valueOf(s.getBody())).isEqualTo(HttpStatus.CREATED);
        assertThat(s.getHeaders().getFirst("X-Request-Id")).isEqualTo("it-trace-42");
        String no = (String) s.getBody().get("dealNo");
        assertThat(events.of(DealSubmittedEnvelope.class, no)).singleElement()
                .extracting(DealSubmittedEnvelope::traceId).isEqualTo("it-trace-42");
    }

    @Test
    void quoteIsSingleUse() {
        Map<String, Object> r = req("1100", "2");
        Map q = quote(r);
        assertThat(post(maker, "/deals", submitBody(q, r, true, null)).getStatusCode()).isEqualTo(HttpStatus.CREATED);
        ResponseEntity<Map> again = post(maker, "/deals", submitBody(q, r, true, null));
        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(again.getBody().get("code")).isEqualTo("TRE-4221");
        assertThat(detailCodes(again)).contains("QUOTE_EXPIRED");
        assertThat(jdbc.queryForObject("select count(*) from treasury.deal where notional=1100", Integer.class)).isEqualTo(1);
    }

    @Test
    void tamperedElementsAreRejected() {
        Map<String, Object> r = req("1200", "2");
        Map q = quote(r);
        Map<String, Object> tampered = new HashMap<>(r);
        tampered.put("notional", "1300");
        ResponseEntity<Map> s = post(maker, "/deals", submitBody(q, tampered, true, null));
        assertThat(s.getBody().get("code")).isEqualTo("TRE-4221");
        assertThat(detailCodes(s)).contains("QUOTE_MISMATCH");
        // 要素不符后报价已作废
        assertThat(detailCodes(post(maker, "/deals", submitBody(q, r, true, null)))).contains("QUOTE_EXPIRED");

        Map<String, Object> r2 = req("1210", "2");
        Map q2 = quote(r2);
        Map<String, Object> b = submitBody(q2, r2, true, null);
        b.put("clientRate", "1.0");
        assertThat(detailCodes(post(maker, "/deals", b))).contains("QUOTE_MISMATCH");
    }

    @Test
    void unacknowledgedWarningsAre422() {
        Map<String, Object> r = req("1300", "60");
        ResponseEntity<Map> s = post(maker, "/deals", submitBody(quote(r), r, false, "客户议价"));
        assertThat(s.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(s.getBody().get("code")).isEqualTo("TRE-4222");
    }

    @Test
    void recoverableErrorKeepsQuote() {
        Map<String, Object> r = req("1350", "60");
        Map q = quote(r);
        assertThat(post(maker, "/deals", submitBody(q, r, false, "客户议价")).getBody().get("code")).isEqualTo("TRE-4222");
        assertThat(post(maker, "/deals", submitBody(q, r, true, null)).getBody().get("code")).isEqualTo("TRE-4223");
        assertThat(post(maker, "/deals", submitBody(q, r, true, "客户议价")).getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    @Test
    void deviationAuthNeedsReason() {
        Map<String, Object> r = req("1400", "60");
        ResponseEntity<Map> s = post(maker, "/deals", submitBody(quote(r), r, true, null));
        assertThat(s.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(s.getBody().get("code")).isEqualTo("TRE-4223");
        Map<String, Object> r2 = req("1410", "60");
        ResponseEntity<Map> ok = post(maker, "/deals", submitBody(quote(r2), r2, true, "客户议价"));
        assertThat(ok.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(ok.getBody().get("deviationReason")).isEqualTo("客户议价");
    }

    @Test
    void makerCannotRejectOwnDeal() {
        String no = newDeal();
        ResponseEntity<Map> r = post(maker, "/deals/" + no + "/reject", Map.of("reason", "x"));
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(r.getBody().get("code")).isEqualTo("TRE-4031");
        assertThat(jdbc.queryForObject("select status from treasury.deal where deal_no=?", String.class, no))
                .isEqualTo("PENDING_REVIEW");
    }

    @Test
    void rejectRequiresReasonAndPublishesEvent() {
        String no = newDeal();
        ResponseEntity<Map> bad = post(checker, "/deals/" + no + "/reject", Map.of("reason", ""));
        assertThat(bad.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(bad.getBody().get("code")).isEqualTo("COM-4000");
        ResponseEntity<Map> ok = post(checker, "/deals/" + no + "/reject", Map.of("reason", "价格不合理"));
        assertThat(ok.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(ok.getBody().get("status")).isEqualTo("REJECTED");
        assertThat(events.of(DealRejectedEnvelope.class, no)).singleElement()
                .satisfies(e -> assertThat(e.payload().reason()).isEqualTo("价格不合理"));
        assertThat(jdbc.queryForObject("select count(*) from treasury.deal_audit where deal_no=? and action='REJECT'",
                Integer.class, no)).isEqualTo(1);
    }

    @Test
    void rejectNonPendingIs409() {
        String no = newDeal();
        assertThat(post(checker, "/deals/" + no + "/reject", Map.of("reason", "a")).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        ResponseEntity<Map> again = post(checker, "/deals/" + no + "/reject", Map.of("reason", "b"));
        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(again.getBody().get("code")).isEqualTo("TRE-4091");
        ResponseEntity<Map> none = post(checker, "/deals/FX-2026-999999/reject", Map.of("reason", "a"));
        assertThat(none.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
