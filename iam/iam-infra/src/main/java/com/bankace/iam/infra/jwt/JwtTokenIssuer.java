package com.bankace.iam.infra.jwt;

import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.iam.application.port.IssuedToken;
import com.bankace.iam.application.port.TokenIssuer;
import com.bankace.iam.domain.user.User;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

/** RS256 access token 签发：iss、sub、jti、iat、exp、username、name、roles、perms（只含高于 NONE 的模块）。 */
@Component
public class JwtTokenIssuer implements TokenIssuer {
    private final JwtEncoder encoder;
    private final IamJwtProperties props;

    public JwtTokenIssuer(JwtEncoder encoder, IamJwtProperties props) {
        this.encoder = encoder;
        this.props = props;
    }

    @Override
    public IssuedToken issue(User user, Map<Module, PermissionLevel> perms) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant exp = now.plus(props.getAccessTtl());
        String jti = UUID.randomUUID().toString();
        Map<String, String> permClaim = new LinkedHashMap<>();
        perms.forEach((m, l) -> {
            if (l != PermissionLevel.NONE) {
                permClaim.put(m.name(), l.name());
            }
        });
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(props.getIssuer())
                .subject(user.id())
                .id(jti)
                .issuedAt(now)
                .expiresAt(exp)
                .claim("username", user.username())
                .claim("name", user.name())
                .claim("roles", user.roles())
                .claim("perms", permClaim)
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(props.getKeyId()).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new IssuedToken(token, jti, exp);
    }
}
