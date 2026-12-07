package com.bankace.iam.infra.jwt;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.core.io.Resource;

@ConfigurationProperties("bankace.iam.jwt")
public class IamJwtProperties {
    private Resource privateKey;
    private Resource publicKey;
    private String keyId;
    private Duration accessTtl = Duration.ofMinutes(15);
    private String issuer = "bankace-iam";

    public Resource getPrivateKey() { return privateKey; }
    public void setPrivateKey(Resource privateKey) { this.privateKey = privateKey; }
    public Resource getPublicKey() { return publicKey; }
    public void setPublicKey(Resource publicKey) { this.publicKey = publicKey; }
    public String getKeyId() { return keyId; }
    public void setKeyId(String keyId) { this.keyId = keyId; }
    public Duration getAccessTtl() { return accessTtl; }
    public void setAccessTtl(Duration accessTtl) { this.accessTtl = accessTtl; }
    public String getIssuer() { return issuer; }
    public void setIssuer(String issuer) { this.issuer = issuer; }
}
