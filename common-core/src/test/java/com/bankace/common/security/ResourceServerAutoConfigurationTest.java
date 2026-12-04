package com.bankace.common.security;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bankace.common.testsupport.TestJwtSupport;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class ResourceServerAutoConfigurationTest {
    static final TestJwtSupport jwt = TestJwtSupport.start();

    @AfterAll static void stop() { jwt.close(); }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("bankace.security.jwk-set-uri", jwt::jwksUri);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = {DataSourceAutoConfiguration.class, KafkaAutoConfiguration.class,
            RedisAutoConfiguration.class, RedisRepositoriesAutoConfiguration.class})
    @Import(Ctl.class)
    static class App {}

    @RestController
    static class Ctl {
        @GetMapping("/secured")
        @RequirePermission(module = Module.TREASURY, level = PermissionLevel.APPROVE)
        String secured() { return CurrentUsers.current().username(); }

        @GetMapping("/actuator/health/x") String open() { return "up"; }
    }

    @Autowired MockMvc mvc;
    @MockitoBean RevokedTokenChecker revoked;

    private String bearer(Map<String, Object> claims) { return "Bearer " + jwt.mint(claims); }

    private Map<String, Object> base(String level) {
        return new HashMap<>(Map.of("sub", "u1", "username", "alice", "roles", List.of("DEALER"),
                "perms", Map.of("TREASURY", level)));
    }

    @Test void resourceServerRejectsMissingToken() throws Exception {
        mvc.perform(get("/secured")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COM-4010"));
    }

    @Test void resourceServerRejectsRevokedToken() throws Exception {
        when(revoked.isRevoked("jti-1")).thenReturn(true);
        var claims = base("APPROVE");
        claims.put("jti", "jti-1");
        mvc.perform(get("/secured").header("Authorization", bearer(claims))).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COM-4010"));
    }

    @Test void resourceServerRejectsWrongIssuer() throws Exception {
        var claims = base("APPROVE");
        claims.put("iss", "evil");
        mvc.perform(get("/secured").header("Authorization", bearer(claims))).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COM-4010"));
    }

    @Test void expiredTokenIs401() throws Exception {
        var claims = base("APPROVE");
        claims.put("iat", java.util.Date.from(java.time.Instant.now().minusSeconds(1800)));
        claims.put("exp", java.util.Date.from(java.time.Instant.now().minusSeconds(900)));
        mvc.perform(get("/secured").header("Authorization", bearer(claims))).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COM-4010"));
    }

    @Test void tokenSignedByOtherKeyIs401() throws Exception {
        try (TestJwtSupport other = TestJwtSupport.start()) {
            mvc.perform(get("/secured").header("Authorization", "Bearer " + other.mint(base("APPROVE"))))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("COM-4010"));
        }
    }

    @Test void tokenWithoutJtiIs401() throws Exception {
        var claims = base("APPROVE");
        claims.put("jti", null);
        mvc.perform(get("/secured").header("Authorization", bearer(claims))).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COM-4010"));
    }

    @Test void revocationCheckerFailureIsFailClosed() throws Exception {
        when(revoked.isRevoked(org.mockito.ArgumentMatchers.anyString())).thenThrow(new IllegalStateException("redis down"));
        mvc.perform(get("/secured").header("Authorization", bearer(base("APPROVE"))))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("COM-4010"));
    }

    @Test void insufficientPermissionIs403() throws Exception {
        mvc.perform(get("/secured").header("Authorization", bearer(base("OPERATE")))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COM-4030"));
    }

    @Test void approverPasses() throws Exception {
        mvc.perform(get("/secured").header("Authorization", bearer(base("APPROVE"))))
                .andExpect(status().isOk());
    }

    @Test void publicPathNeedsNoToken() throws Exception {
        mvc.perform(get("/actuator/health/x")).andExpect(status().isOk());
    }
}
