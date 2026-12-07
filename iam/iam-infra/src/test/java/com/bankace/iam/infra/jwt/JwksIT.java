package com.bankace.iam.infra.jwt;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.iam.AbstractIamIT;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

class JwksIT extends AbstractIamIT {
    @Autowired TestRestTemplate rest;
    @Autowired JdbcTemplate jdbc;
    @LocalServerPort int port;

    @Test
    void jwksVerifiesIssuedToken() {
        JsonNode jwks = rest.getForObject("/.well-known/jwks.json", JsonNode.class);
        JsonNode k = jwks.get("keys").get(0);
        assertThat(k.get("kty").asText()).isEqualTo("RSA");
        assertThat(k.get("kid").asText()).isEqualTo(KEY_ID);
        assertThat(k.get("alg").asText()).isEqualTo("RS256");
        assertThat(k.get("use").asText()).isEqualTo("sig");
        assertThat(k.has("d")).isFalse();

        String token = rest.postForObject("/auth/login", Map.of("username", "demo_biz", "password", PASSWORD),
                JsonNode.class).get("accessToken").asText();
        Jwt jwt = NimbusJwtDecoder.withJwkSetUri("http://localhost:" + port + "/.well-known/jwks.json")
                .jwsAlgorithm(SignatureAlgorithm.RS256).build().decode(token);
        assertThat(jwt.getSubject()).isEqualTo("U-1006");
        assertThat(jwt.getClaimAsMap("perms")).hasSize(7);
    }

    @Test
    void seedMatrixMatchesSpec() {
        assertThat(jdbc.queryForObject(
                "SELECT level FROM iam.iam_role_permission WHERE role_code='RISK_MANAGER' AND module='TREASURY'",
                String.class)).isEqualTo("APPROVE");
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM iam.iam_role_permission WHERE role_code='SYS_ADMIN' AND level='ADMIN'",
                Integer.class)).isEqualTo(7);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM iam.iam_role", Integer.class)).isEqualTo(6);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM iam.iam_user", Integer.class)).isEqualTo(6);
    }
}
