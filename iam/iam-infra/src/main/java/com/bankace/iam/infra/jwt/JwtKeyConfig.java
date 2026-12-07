package com.bankace.iam.infra.jwt;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** 从 PEM（PKCS#8 私钥 / X.509 公钥）加载 RSA 密钥对。 */
@Configuration(proxyBeanMethods = false)
public class JwtKeyConfig {

    @Bean
    RSAKey iamRsaKey(IamJwtProperties props) {
        if (props.getPrivateKey() == null || props.getPublicKey() == null || props.getKeyId() == null) {
            throw new IllegalStateException("缺少配置 bankace.iam.jwt.private-key / public-key / key-id");
        }
        try {
            RSAPrivateKey priv = (RSAPrivateKey) KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(pem(props.getPrivateKey())));
            RSAPublicKey pub = (RSAPublicKey) KeyFactory.getInstance("RSA")
                    .generatePublic(new X509EncodedKeySpec(pem(props.getPublicKey())));
            return new RSAKey.Builder(pub).privateKey(priv).keyID(props.getKeyId())
                    .keyUse(KeyUse.SIGNATURE).algorithm(JWSAlgorithm.RS256).build();
        } catch (Exception e) {
            throw new IllegalStateException("加载 JWT 密钥失败", e);
        }
    }

    @Bean
    JwtEncoder iamJwtEncoder(RSAKey key) {
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key)));
    }

    private static byte[] pem(Resource r) throws IOException {
        try (InputStream in = r.getInputStream()) {
            String s = new String(in.readAllBytes(), StandardCharsets.US_ASCII)
                    .replaceAll("-----(BEGIN|END)[A-Z ]+-----", "").replaceAll("\\s", "");
            return Base64.getDecoder().decode(s);
        }
    }
}
