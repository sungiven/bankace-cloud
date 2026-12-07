package com.bankace.iam.infra.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.iam.AbstractIamIT;
import com.fasterxml.jackson.databind.JsonNode;
import com.nimbusds.jwt.SignedJWT;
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
import org.springframework.jdbc.core.JdbcTemplate;

class RefreshLogoutIT extends AbstractIamIT {
    @Autowired TestRestTemplate rest;
    @Autowired StringRedisTemplate redis;
    @Autowired JdbcTemplate jdbc;

    private JsonNode login(String u) {
        return rest.postForEntity("/auth/login", Map.of("username", u, "password", PASSWORD), JsonNode.class).getBody();
    }

    private ResponseEntity<JsonNode> refresh(String rt) {
        return rest.postForEntity("/auth/refresh", Map.of("refreshToken", rt), JsonNode.class);
    }

    private ResponseEntity<JsonNode> get(String path, String token) {
        HttpHeaders h = new HttpHeaders();
        if (token != null) {
            h.setBearerAuth(token);
        }
        return rest.exchange(path, HttpMethod.GET, new HttpEntity<>(h), JsonNode.class);
    }

    @Test
    void refreshRotatesToken() {
        JsonNode l = login("chenming");
        String old = l.get("refreshToken").asText();
        ResponseEntity<JsonNode> r = refresh(old);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        String fresh = r.getBody().get("refreshToken").asText();
        assertThat(fresh).isNotEqualTo(old);
        assertThat(get("/me", r.getBody().get("accessToken").asText()).getStatusCode()).isEqualTo(HttpStatus.OK);
        ResponseEntity<JsonNode> reuse = refresh(old);
        assertThat(reuse.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(reuse.getBody().get("code").asText()).isEqualTo("IAM-1004");
        assertThat(refresh(fresh).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void unknownRefreshTokenIs401() {
        ResponseEntity<JsonNode> r = refresh("garbage");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(r.getBody().get("code").asText()).isEqualTo("IAM-1004");
    }

    @Test
    void refreshForDisabledUserIsRejected() {
        String rt = login("lina").get("refreshToken").asText();
        jdbc.update("UPDATE iam.iam_user SET status='DISABLED' WHERE username='lina'");
        try {
            ResponseEntity<JsonNode> r = refresh(rt);
            assertThat(r.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(r.getBody().get("code").asText()).isEqualTo("IAM-1002");
        } finally {
            jdbc.update("UPDATE iam.iam_user SET status='ACTIVE' WHERE username='lina'");
        }
    }

    @Test
    void refreshReflectsCurrentRoles() throws Exception {
        String rt = login("chenming").get("refreshToken").asText();
        jdbc.update("INSERT INTO iam.iam_user_role (user_id, role_code) "
                + "SELECT id, 'OPERATIONS' FROM iam.iam_user WHERE username='chenming'");
        try {
            String at = refresh(rt).getBody().get("accessToken").asText();
            assertThat(SignedJWT.parse(at).getJWTClaimsSet().getStringListClaim("roles")).contains("OPERATIONS");
        } finally {
            jdbc.update("DELETE FROM iam.iam_user_role WHERE role_code='OPERATIONS' "
                    + "AND user_id=(SELECT id FROM iam.iam_user WHERE username='chenming')");
        }
    }

    @Test
    void logoutRevokesAccessToken() throws Exception {
        JsonNode l = login("chenming");
        String at = l.get("accessToken").asText();
        String rt = l.get("refreshToken").asText();
        String jti = SignedJWT.parse(at).getJWTClaimsSet().getJWTID();
        assertThat(get("/me", at).getStatusCode()).isEqualTo(HttpStatus.OK);

        HttpHeaders h = new HttpHeaders();
        h.setBearerAuth(at);
        ResponseEntity<Void> out = rest.exchange("/auth/logout", HttpMethod.POST,
                new HttpEntity<>(Map.of("refreshToken", rt), h), Void.class);
        assertThat(out.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(redis.hasKey("iam:revoked:" + jti)).isTrue();
        assertThat(redis.getExpire("iam:revoked:" + jti)).isPositive();
        assertThat(get("/me", at).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(refresh(rt).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void logoutRequiresAuthentication() {
        ResponseEntity<JsonNode> r = rest.postForEntity("/auth/logout", Map.of(), JsonNode.class);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}
