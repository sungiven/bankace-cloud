package com.bankace.iam;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT)
public abstract class AbstractIamIT {
    protected static final String KEY_ID = "test-key-1";
    protected static final String PASSWORD = "Bankace@2026";

    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16");
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7").withExposedPorts(6379);
    /** JWKS URI 在上下文启动期就要用到，${local.server.port} 此时尚不可解析，故预先选定空闲端口。 */
    static final int PORT = freePort();
    static Path privatePem;
    static Path publicPem;

    static {
        PG.start();
        REDIS.start();
        try {
            KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
            g.initialize(2048);
            KeyPair kp = g.generateKeyPair();
            Path dir = Files.createTempDirectory("iam-test-keys");
            privatePem = dir.resolve("private.pem");
            publicPem = dir.resolve("public.pem");
            Files.writeString(privatePem, pem("PRIVATE KEY", kp.getPrivate().getEncoded()));
            Files.writeString(publicPem, pem("PUBLIC KEY", kp.getPublic().getEncoded()));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static int freePort() {
        try (java.net.ServerSocket s = new java.net.ServerSocket(0)) {
            return s.getLocalPort();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String pem(String type, byte[] der) {
        return "-----BEGIN " + type + "-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(der)
                + "\n-----END " + type + "-----\n";
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", PG::getJdbcUrl);
        r.add("spring.datasource.username", PG::getUsername);
        r.add("spring.datasource.password", PG::getPassword);
        r.add("spring.data.redis.host", REDIS::getHost);
        r.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        r.add("bankace.iam.initial-password", () -> PASSWORD);
        r.add("bankace.iam.jwt.key-id", () -> KEY_ID);
        r.add("bankace.iam.jwt.private-key", () -> "file:" + privatePem);
        r.add("bankace.iam.jwt.public-key", () -> "file:" + publicPem);
        r.add("server.port", () -> PORT);
        r.add("bankace.security.jwk-set-uri", () -> "http://localhost:" + PORT + "/.well-known/jwks.json");
    }
}
