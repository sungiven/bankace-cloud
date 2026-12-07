package com.bankace.treasury.infra.query;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.treasury.AbstractTreasuryIT;
import com.bankace.treasury.SeedReset;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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

/** 下钻查询。共享库：本类批准成交会改动种子行，前后都恢复种子；账本断言按"批准前后增量"。 */
@SuppressWarnings({"rawtypes", "unchecked"})
class TreasuryQueryIT extends AbstractTreasuryIT {
    @Autowired TestRestTemplate rest;
    @Autowired JdbcTemplate jdbc;

    final String maker = tokenFor("chenming", Map.of("TREASURY", "APPROVE"));
    final String checker = JWT.token("U-liuyang", "liuyang", List.of("RISK_MANAGER"), Map.of("TREASURY", "APPROVE"));
    final String viewer = tokenFor("viewer", Map.of("TREASURY", "VIEW"));
    final String noTreasury = tokenFor("nobody", Map.of("IAM", "VIEW"));

    @BeforeEach
    @AfterEach
    void resetToSeed() { SeedReset.reset(jdbc); }

    ResponseEntity<Map> call(String token, HttpMethod m, String url, Object body) {
        HttpHeaders h = new HttpHeaders();
        if (token != null) h.setBearerAuth(token);
        return rest.exchange(url, m, new HttpEntity<>(body, h), Map.class);
    }

    ResponseEntity<List> list(String url) {
        HttpHeaders h = new HttpHeaders();
        h.setBearerAuth(viewer);
        return rest.exchange(url, HttpMethod.GET, new HttpEntity<>(h), List.class);
    }

    String bookCase1() {
        return book("CITI_FX", "1000000", "SVC-2026-331");
    }

    String book(String cp, String notional, String contractNo) {
        Map<String, Object> r = new HashMap<>(Map.of("pair", "EUR/USD", "side", "BUY", "notional", notional,
                "spreadMethod", "PIPS", "spreadValue", "2", "counterpartyCode", cp, "valueDate", "2026-11-13"));
        if (contractNo != null) r.put("contractNo", contractNo);
        Map q = call(maker, HttpMethod.POST, "/quotes", r).getBody();
        Map<String, Object> b = new HashMap<>();
        b.put("quoteId", q.get("quoteId"));
        b.put("request", r);
        b.put("clientRate", q.get("clientRate"));
        b.put("book", "FX-SPOT");
        b.put("acknowledgeWarnings", true);
        ResponseEntity<Map> s = call(maker, HttpMethod.POST, "/deals", b);
        assertThat(s.getStatusCode()).as(String.valueOf(s.getBody())).isEqualTo(HttpStatus.CREATED);
        String no = (String) s.getBody().get("dealNo");
        ResponseEntity<Map> a = call(checker, HttpMethod.POST, "/deals/" + no + "/approve", Map.of("comment", "同意"));
        assertThat(a.getStatusCode()).as(String.valueOf(a.getBody())).isEqualTo(HttpStatus.OK);
        return no;
    }

    Map account(String code, String ccy) {
        List<Map> all = list("/ledger/accounts").getBody();
        return all.stream().filter(m -> code.equals(m.get("accountCode")) && ccy.equals(m.get("currency")))
                .findFirst().orElse(Map.of("credit", 0, "debit", 0, "net", 0));
    }

    BigDecimal num(Object o) { return new BigDecimal(String.valueOf(o)); }

    @Test
    void drillDownFromLedgerToDeal() {
        BigDecimal before = num(account("6011", "USD").get("credit"));
        String no = bookCase1();

        Map acc = account("6011", "USD");
        assertThat(num(acc.get("credit")).subtract(before)).isEqualByComparingTo("200.00");
        assertThat(num(acc.get("net"))).isEqualByComparingTo(num(acc.get("debit")).subtract(num(acc.get("credit"))));

        List<Map> deals = list("/ledger/accounts/6011/USD/deals").getBody();
        assertThat(deals).anySatisfy(d -> {
            assertThat(d.get("dealNo")).isEqualTo(no);
            assertThat(d.get("dc")).isEqualTo("C");
            assertThat(num(d.get("amount"))).isEqualByComparingTo("200.00");
        });

        List<Map> lines = list("/journal-entries?dealNo=" + no).getBody();
        assertThat(lines).hasSize(5);
        assertThat(lines).extracting(m -> m.get("lineNo")).containsExactly(1, 2, 3, 4, 5);
        assertThat(list("/journal-entries?dealNo=" + no + "&account=6011").getBody()).hasSize(1);

        ResponseEntity<Map> d = call(viewer, HttpMethod.GET, "/deals/" + no, null);
        assertThat(d.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(d.getBody().get("status")).isEqualTo("ACTIVE");
        assertThat(d.getBody().get("contractNo")).isEqualTo("SVC-2026-331");
        assertThat((List) d.getBody().get("audit")).hasSizeGreaterThanOrEqualTo(2);
        List<Map> active = list("/deals?status=ACTIVE").getBody();
        assertThat(active).extracting(m -> m.get("dealNo")).contains(no);

        assertThat(list("/mt-messages?dealNo=" + no).getBody()).hasSize(1);
        List<Map> pos = list("/positions").getBody();
        assertThat(pos).extracting(m -> m.get("currency")).contains("EUR", "USD");
        assertThat(list("/nostro").getBody()).hasSize(5);
        List<Map> contracts = list("/contracts").getBody();
        assertThat(contracts).anySatisfy(c -> {
            assertThat(c.get("contractNo")).isEqualTo("SVC-2026-331");
            assertThat((List) c.get("dealNos")).contains(no);
        });
    }

    @Test
    void limitsShowRatios() {
        bookCase1();
        List<Map> limits = list("/limits").getBody();
        Map citi = limits.stream().filter(m -> "CITI_FX".equals(m.get("refKey"))).findFirst().orElseThrow();
        assertThat(citi.get("level")).isEqualTo("COUNTERPARTY");
        assertThat(num(citi.get("ratio"))).isEqualByComparingTo("43.56");
        assertThat(num(citi.get("used"))).isEqualByComparingTo("3485000");
        assertThat(num(citi.get("limit"))).isEqualByComparingTo("8000000");
    }

    @Test
    void viewPermissionRequired() {
        assertThat(call(noTreasury, HttpMethod.GET, "/deals", null).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(call(noTreasury, HttpMethod.GET, "/limits", null).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(call(noTreasury, HttpMethod.GET, "/ledger/accounts", null).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(call(null, HttpMethod.GET, "/deals", null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void badParamsAre400AndUnknownDealIs404() {
        for (String url : List.of("/deals?size=201", "/deals?size=0", "/deals?page=-1", "/deals?status=BOGUS",
                "/journal-entries?size=1000", "/ledger/accounts/6011/USD/deals?size=201", "/mt-messages?size=201")) {
            ResponseEntity<Map> r = call(viewer, HttpMethod.GET, url, null);
            assertThat(r.getStatusCode()).as(url).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(r.getBody().get("code")).as(url).isEqualTo("COM-4000");
        }
        ResponseEntity<Map> r = call(viewer, HttpMethod.GET, "/deals/FX-2026-999999", null);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(r.getBody().get("code")).isEqualTo("TRE-4041");
        bookCase1();
        book("JPM_LDN", "1000", null);
        assertThat(list("/ledger/accounts/6011/USD/deals?size=1").getBody()).hasSize(1);
        assertThat(list("/ledger/accounts/6011/USD/deals").getBody().size()).isGreaterThanOrEqualTo(2);
        assertThat(list("/deals?size=200").getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
