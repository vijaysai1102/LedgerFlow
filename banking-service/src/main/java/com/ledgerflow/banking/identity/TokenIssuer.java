package com.ledgerflow.banking.identity;

import com.ledgerflow.banking.common.Hashing;
import com.ledgerflow.banking.config.SecurityProperties;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

@Component
class TokenIssuer {

    private static final int REFRESH_TOKEN_BYTES = 32;

    private final SecureRandom random = new SecureRandom();
    private final JwtEncoder encoder;
    private final RefreshTokenRepository refreshTokens;
    private final SecurityProperties properties;
    private final Clock clock;

    TokenIssuer(JwtEncoder encoder, RefreshTokenRepository refreshTokens, SecurityProperties properties, Clock clock) {
        this.encoder = encoder;
        this.refreshTokens = refreshTokens;
        this.properties = properties;
        this.clock = clock;
    }

    IssuedTokens issue(User user, UUID familyId) {
        Instant now = clock.instant();
        Instant accessExpiry = now.plus(properties.accessTokenTtl());
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .subject(user.getId().toString())
                .id(UUID.randomUUID().toString())
                .issuedAt(now)
                .expiresAt(accessExpiry)
                .claim("roles", user.getRoles().stream().map(Enum::name).sorted().toList())
                .build();
        String accessToken = encoder.encode(
                JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();

        byte[] randomBytes = new byte[REFRESH_TOKEN_BYTES];
        random.nextBytes(randomBytes);
        String refreshToken = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        refreshTokens.save(new RefreshToken(user.getId(), familyId, Hashing.sha256Hex(refreshToken), now,
                now.plus(properties.refreshTokenTtl())));
        return new IssuedTokens(accessToken, accessExpiry, refreshToken, UserProfile.from(user));
    }
}
