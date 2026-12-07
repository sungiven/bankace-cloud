package com.bankace.treasury.infra.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.treasury.AbstractTreasuryIT;
import com.bankace.treasury.application.port.QuoteStore;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

@SuppressWarnings({"rawtypes", "unchecked"})
class QuoteControllerIT extends AbstractTreasuryIT {
    @Autowired TestRestTemplate rest;
    @Autowired StringRedisTemplate redis;
    @Autowired QuoteStore store;

    Map<String, Object> body(String cp, String notional, String contract) {
        Map<String, Object> m = new HashMap<>(Map.of("pair", "EUR/USD", "side", "BUY", "notional", notional,
                "spreadMethod", "PIPS", "spreadValue", "2", "counterpartyCode", cp, "valueDate", "2026-11-13"));
        if (contract != null) m.put("contractNo", contract);
        return m;
    }

    ResponseEntity<Map> post(String token, Map<String, Object> b) {
        HttpHeaders h = new HttpHeaders();
        if (token != null) h.setBearerAuth(token);
        return rest.exchange("/quotes", HttpMethod.POST, new HttpEntity<>(b, h), Map.class);
    }

    @Test
    void quoteEndpointReturnsPricingAndExpiry() {
        ResponseEntity<Map> r = post(tokenFor("chenming", Map.of("TREASURY", "OPERATE")),
                body("CITI_FX", "1000000", "SVC-2026-331"));
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map b = r.getBody();
        assertThat(new BigDecimal(b.get("clientRate").toString())).isEqualByComparingTo("1.0854");
        assertThat(new BigDecimal(b.get("counterAmount").toString())).isEqualByComparingTo("1085400");
        assertThat(new BigDecimal(b.get("usdEquivalent").toString())).isEqualByComparingTo("1085000");
        String id = (String) b.get("quoteId");
        assertThat(id).isNotBlank();
        Instant exp = Instant.parse((String) b.get("expiresAt"));
        assertThat(Duration.between(Instant.now(), exp).toSeconds()).isBetween(25L, 31L);
        assertThat(redis.getExpire("treasury:quote:" + id)).isBetween(20L, 30L);
        assertThat(store.take(id)).isPresent();
        assertThat(store.take(id)).isEmpty();
    }

    @Test
    void negativeSpreadIs400() {
        Map<String, Object> b = body("JPM_LDN", "1000", null);
        b.put("spreadValue", "-5");
        ResponseEntity<Map> r = post(tokenFor("chenming", Map.of("TREASURY", "OPERATE")), b);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(r.getBody().get("code")).isEqualTo("COM-4000");
        assertThat(r.getBody().get("details").toString()).contains("spreadValue");
    }

    @Test
    void quoteWithBlockReturnsNoQuoteId() {
        ResponseEntity<Map> r = post(tokenFor("chenming", Map.of("TREASURY", "OPERATE")), body("CITI_FX", "1000000", null));
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody().get("quoteId")).isNull();
        assertThat(r.getBody().get("checks").toString()).contains("CONTRACT_REQUIRED");
    }

    @Test
    void unneededContractNoIsDroppedFromStoredQuote() {
        // JPM_LDN 非居民：传入他人合同号，规则未触发 → 报价不携带合同号
        ResponseEntity<Map> r = post(tokenFor("chenming", Map.of("TREASURY", "OPERATE")),
                body("JPM_LDN", "100", "SVC-2026-331"));
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        String id = (String) r.getBody().get("quoteId");
        assertThat(id).isNotBlank();
        assertThat(store.take(id).orElseThrow().request().contractNo()).isNull();
    }

    @Test
    void quoteRequiresOperate() {
        assertThat(post(tokenFor("viewer", Map.of("TREASURY", "VIEW")), body("CITI_FX", "1000000", "SVC-2026-331"))
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(post(null, body("CITI_FX", "1", null)).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void unknownReferenceIs400() {
        ResponseEntity<Map> r = post(tokenFor("chenming", Map.of("TREASURY", "OPERATE")), body("NOPE", "100", null));
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(r.getBody().get("code")).isEqualTo("TRE-4001");
    }
}
