package com.bankace.common.testsupport;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.io.IOException;
import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

/**
 * 测试用 JWT 支持：生成 RSA 2048 密钥对，用 MockWebServer 提供 JWKS，并签发 RS256 令牌。
 * 随 common-core test-jar 发布，供各服务集成测试使用。
 */
public final class TestJwtSupport implements AutoCloseable {
    public static final String DEFAULT_ISSUER = "bankace-iam";

    private final RSAKey key;
    private final MockWebServer server;

    private TestJwtSupport(RSAKey key, MockWebServer server) {
        this.key = key;
        this.server = server;
    }

    public static TestJwtSupport start() {
        try {
            RSAKey key = new RSAKeyGenerator(2048).keyID(UUID.randomUUID().toString()).generate();
            String jwks = new JWKSet(key.toPublicJWK()).toString();
            MockWebServer server = new MockWebServer();
            server.setDispatcher(new Dispatcher() {
                @Override public MockResponse dispatch(RecordedRequest request) {
                    return new MockResponse().setHeader("Content-Type", "application/json").setBody(jwks);
                }
            });
            server.start();
            return new TestJwtSupport(key, server);
        } catch (JOSEException | IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public String jwksUri() {
        return server.url("/.well-known/jwks.json").toString();
    }

    /** 签发令牌；iss/jti/iat/exp 缺省为 bankace-iam/随机UUID/now/now+15m，claims 中给出则覆盖。 */
    public String mint(Map<String, Object> claims) {
        Map<String, Object> all = new HashMap<>();
        Instant now = Instant.now();
        all.put("iss", DEFAULT_ISSUER);
        all.put("jti", UUID.randomUUID().toString());
        all.put("iat", Date.from(now));
        all.put("exp", Date.from(now.plusSeconds(15 * 60)));
        all.putAll(claims);
        try {
            JWTClaimsSet.Builder b = new JWTClaimsSet.Builder();
            all.forEach(b::claim);
            SignedJWT jwt = new SignedJWT(
                    new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), b.build());
            jwt.sign(new RSASSASigner(key));
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    public String token(String userId, String username, List<String> roles, Map<String, String> perms) {
        return mint(Map.of("sub", userId, "username", username, "name", username, "roles", roles, "perms", perms));
    }

    @Override
    public void close() {
        try {
            server.shutdown();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
