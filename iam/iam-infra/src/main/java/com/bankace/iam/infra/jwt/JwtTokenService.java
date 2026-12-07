package com.bankace.iam.infra.jwt;

import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.iam.infra.user.UserEntity;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
public class JwtTokenService {
    private final JwtEncoder encoder;
    private final IamJwtProperties props;

    public JwtTokenService(JwtEncoder encoder, IamJwtProperties props) {
        this.encoder = encoder;
        this.props = props;
    }

    public IssuedToken issue(UserEntity user, List<String> roles, Map<Module, PermissionLevel> perms) {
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
                .subject(user.getId())
                .id(jti)
                .issuedAt(now)
                .expiresAt(exp)
                .claim("username", user.getUsername())
                .claim("name", user.getName())
                .claim("roles", roles)
                .claim("perms", permClaim)
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(props.getKeyId()).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new IssuedToken(token, jti, exp);
    }
}
