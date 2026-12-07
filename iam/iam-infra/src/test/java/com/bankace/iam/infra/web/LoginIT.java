package com.bankace.iam.infra.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.iam.AbstractIamIT;
import com.bankace.iam.infra.redis.RedisLoginAttemptCounter;
import com.fasterxml.jackson.databind.JsonNode;
import com.nimbusds.jwt.SignedJWT;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

class LoginIT extends AbstractIamIT {
    @Autowired TestRestTemplate rest;
    @Autowired JdbcTemplate jdbc;

    private ResponseEntity<JsonNode> login(String u, String p, HttpHeaders h) {
        return rest.postForEntity("/auth/login", new HttpEntity<>(Map.of("username", u, "password", p), h),
                JsonNode.class);
    }

    @Test
    void loginIssuesRs256TokenWithPermissionClaims() throws Exception {
        ResponseEntity<JsonNode> res = login("chenming", PASSWORD, new HttpHeaders());
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(res.getBody().get("tokenType").asText()).isEqualTo("Bearer");
        assertThat(res.getBody().get("refreshToken").asText()).isNotBlank();
        SignedJWT jwt = SignedJWT.parse(res.getBody().get("accessToken").asText());
        assertThat(jwt.getHeader().getAlgorithm().getName()).isEqualTo("RS256");
        assertThat(jwt.getHeader().getKeyID()).isEqualTo(KEY_ID);
        var c = jwt.getJWTClaimsSet();
        assertThat(c.getIssuer()).isEqualTo("bankace-iam");
        assertThat(c.getStringClaim("username")).isEqualTo("chenming");
        assertThat(c.getStringListClaim("roles")).containsExactly("TRADER");
        Map<String, Object> perms = c.getJSONObjectClaim("perms");
        assertThat(perms.get("TREASURY")).isEqualTo("OPERATE");
        assertThat(perms.get("COMPLIANCE")).isNull();
        assertThat(c.getJWTID()).isNotBlank();
        assertThat((c.getExpirationTime().getTime() - c.getIssueTime().getTime()) / 1000).isEqualTo(900);
        assertThat(res.getBody().get("expiresIn").asLong()).isBetween(890L, 900L);
    }

    @Test
    void wrongPasswordIs401AndLogged() {
        HttpHeaders h = new HttpHeaders();
        h.add("X-Real-IP", "10.1.2.3");
        h.add("X-Forwarded-For", "10.9.9.9");
        h.add("User-Agent", "it-agent");
        ResponseEntity<JsonNode> res = login("lina", "nope", h);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(res.getBody().get("code").asText()).isEqualTo("IAM-1001");
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM iam.iam_login_log ORDER BY id DESC LIMIT 1");
        assertThat(row.get("success")).isEqualTo(false);
        assertThat(row.get("username")).isEqualTo("lina");
        assertThat(row.get("failure_reason")).isEqualTo("BAD_CREDENTIALS");
        assertThat(row.get("ip")).isEqualTo("10.1.2.3");
        assertThat(row.get("user_agent")).isEqualTo("it-agent");
    }

    @Test
    void forwardedForIsIgnoredWithoutRealIp() {
        HttpHeaders h = new HttpHeaders();
        h.add("X-Forwarded-For", "6.6.6.6");
        login("xff_probe", "nope", h);
        String ip = jdbc.queryForObject(
                "SELECT ip FROM iam.iam_login_log WHERE username='xff_probe' ORDER BY id DESC LIMIT 1", String.class);
        assertThat(ip).isNotEqualTo("6.6.6.6").isIn("127.0.0.1", "0:0:0:0:0:0:0:1");
    }

    @Test
    void disabledUserCannotLogin() {
        ResponseEntity<JsonNode> res = login("zhouli", PASSWORD, new HttpHeaders());
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(res.getBody().get("code").asText()).isEqualTo("IAM-1002");
    }

    @Test
    void successfulLoginIsLogged() {
        login("liuyang", PASSWORD, new HttpHeaders());
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT * FROM iam.iam_login_log WHERE username='liuyang' ORDER BY id DESC LIMIT 1");
        assertThat(row.get("success")).isEqualTo(true);
        assertThat(jdbc.queryForObject("SELECT last_login_at IS NOT NULL FROM iam.iam_user WHERE username='liuyang'",
                Boolean.class)).isTrue();
    }

    @Test
    void unknownUserIs401BadCredentialsAndLogged() {
        ResponseEntity<JsonNode> res = login("no_such_user", "whatever", new HttpHeaders());
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(res.getBody().get("code").asText()).isEqualTo("IAM-1001");
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM iam.iam_login_log WHERE username='no_such_user'");
        assertThat(row.get("success")).isEqualTo(false);
        assertThat(row.get("failure_reason")).isEqualTo("BAD_CREDENTIALS");
    }

    @Test
    void parallelWrongPasswordsCannotExceedAttemptLimit() throws Exception {
        int n = 20;
        var pool = java.util.concurrent.Executors.newFixedThreadPool(n);
        var start = new java.util.concurrent.CountDownLatch(1);
        java.util.List<java.util.concurrent.Future<Integer>> fs = new java.util.ArrayList<>();
        for (int i = 0; i < n; i++) {
            fs.add(pool.submit(() -> {
                start.await();
                return login("lina_parallel_probe", "bad", new HttpHeaders()).getStatusCode().value();
            }));
        }
        start.countDown();
        int c401 = 0;
        int c423 = 0;
        for (var f : fs) {
            int code = f.get();
            if (code == 401) c401++;
            else if (code == 423) c423++;
        }
        pool.shutdown();
        assertThat(c401).isLessThanOrEqualTo(5);
        assertThat(c401 + c423).isEqualTo(n);
    }

    @Autowired org.springframework.data.redis.core.StringRedisTemplate redis;

    @Test
    void lockingFailureResetsTtlToFullLockDuration() {
        // 模拟：前 4 次失败发生在约 14 分 59 秒前，窗口只剩 1 秒
        String key = RedisLoginAttemptCounter.key("lock_ttl_probe");
        redis.opsForValue().set(key, "4", java.time.Duration.ofSeconds(1));
        assertThat(login("lock_ttl_probe", "bad", new HttpHeaders()).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        Long ttlMs = redis.getExpire(key, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertThat(ttlMs).isBetween(java.time.Duration.ofMinutes(15).minusSeconds(10).toMillis(),
                java.time.Duration.ofMinutes(15).toMillis());
        // 锁定期间的后续尝试不延长锁定
        redis.expire(key, java.time.Duration.ofMinutes(10));
        assertThat(login("lock_ttl_probe", "bad", new HttpHeaders()).getStatusCode().value()).isEqualTo(423);
        assertThat(redis.getExpire(key, java.util.concurrent.TimeUnit.MILLISECONDS))
                .isLessThanOrEqualTo(java.time.Duration.ofMinutes(10).toMillis());
    }

    @Test
    void fiveFailuresLockAccount() {
        for (int i = 0; i < 5; i++) {
            assertThat(login("zhaomin", "bad", new HttpHeaders()).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }
        ResponseEntity<JsonNode> res = login("zhaomin", PASSWORD, new HttpHeaders());
        assertThat(res.getStatusCode().value()).isEqualTo(423);
        assertThat(res.getBody().get("code").asText()).isEqualTo("IAM-1003");
    }
}
