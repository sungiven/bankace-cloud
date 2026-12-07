package com.bankace.common.security;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("bankace.security")
public class BankaceSecurityProperties {
    private String jwkSetUri;
    private String issuer = "bankace-iam";
    private List<String> publicPaths = List.of("/actuator/health/**");
    private final Revocation revocation = new Revocation();

    /** jti 吊销检查。默认启用：此时必须存在 RevokedTokenChecker（如 Redis），否则启动失败。 */
    public static class Revocation {
        private boolean enabled = true;

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
    }

    public Revocation getRevocation() { return revocation; }

    public String getJwkSetUri() { return jwkSetUri; }
    public void setJwkSetUri(String jwkSetUri) { this.jwkSetUri = jwkSetUri; }
    public String getIssuer() { return issuer; }
    public void setIssuer(String issuer) { this.issuer = issuer; }
    public List<String> getPublicPaths() { return publicPaths; }
    public void setPublicPaths(List<String> publicPaths) { this.publicPaths = publicPaths; }
}
