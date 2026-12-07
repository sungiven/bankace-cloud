package com.bankace.iam.infra.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.iam.AbstractIamIT;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class MeIT extends AbstractIamIT {
    @Autowired TestRestTemplate rest;

    private ResponseEntity<JsonNode> get(String path, String user) {
        String at = rest.postForEntity("/auth/login", Map.of("username", user, "password", PASSWORD), JsonNode.class)
                .getBody().get("accessToken").asText();
        HttpHeaders h = new HttpHeaders();
        h.setBearerAuth(at);
        return rest.exchange(path, HttpMethod.GET, new HttpEntity<>(h), JsonNode.class);
    }

    @Test
    void meReturnsAllSevenModules() {
        JsonNode b = get("/me", "chenming").getBody();
        assertThat(b.get("username").asText()).isEqualTo("chenming");
        assertThat(b.get("userId").asText()).isNotBlank();
        assertThat(b.get("name").asText()).isNotBlank();
        assertThat(b.get("roles").get(0).asText()).isEqualTo("TRADER");
        JsonNode p = b.get("permissions");
        assertThat(p.size()).isEqualTo(7);
        assertThat(p.get("TREASURY").asText()).isEqualTo("OPERATE");
        for (String m : new String[] {"WEALTH", "COMPLIANCE", "FATCA", "WORKFLOW", "REPORTS", "SYSTEM"}) {
            assertThat(p.get(m).asText()).isEqualTo("NONE");
        }
    }

    @Test
    void permissionMatrixRequiresSystemView() {
        assertThat(get("/permission-matrix", "chenming").getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        ResponseEntity<JsonNode> ok = get("/permission-matrix", "demo_biz");
        assertThat(ok.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(ok.getBody().size()).isEqualTo(6);
        JsonNode trader = null;
        for (JsonNode n : ok.getBody()) {
            assertThat(n.get("permissions").size()).isEqualTo(7);
            if ("TRADER".equals(n.get("role").asText())) {
                trader = n;
            }
        }
        assertThat(trader.get("roleName").asText()).isEqualTo("交易员");
        assertThat(trader.get("permissions").get("TREASURY").asText()).isEqualTo("OPERATE");
    }
}
