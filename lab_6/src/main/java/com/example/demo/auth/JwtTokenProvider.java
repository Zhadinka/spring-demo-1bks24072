package com.example.demo.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.stereotype.Component;

import com.example.demo.model.UserAccount;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class JwtTokenProvider {

    public static final String ACCESS_TYPE = "access";
    public static final String REFRESH_TYPE = "refresh";

    private final UserDetailsService userDetailsService;
    private final Clock clock;

    @Value("${jwt.secret}")
    private String secret;

    @Value("${jwt.access-expiration-ms:900000}")
    private long accessExpirationMs;

    @Value("${jwt.refresh-expiration-ms:604800000}")
    private long refreshExpirationMs;

    public GeneratedToken createAccessToken(UserAccount account) {
        return createToken(account, ACCESS_TYPE, Duration.ofMillis(accessExpirationMs));
    }

    public GeneratedToken createRefreshToken(UserAccount account) {
        return createToken(account, REFRESH_TYPE, Duration.ofMillis(refreshExpirationMs));
    }

    private GeneratedToken createToken(UserAccount account, String type, Duration lifetime) {
        if (lifetime.isZero() || lifetime.isNegative()) {
            throw new IllegalStateException("JWT token lifetime must be positive");
        }

        // JWT NumericDate имеет секундную точность: сохраняем в БД ровно тот exp,
        // который попадёт в payload после сериализации.
        Instant issuedAt = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        Instant expiresAt = issuedAt.plus(lifetime).truncatedTo(ChronoUnit.SECONDS);
        if (!expiresAt.isAfter(issuedAt)) {
            throw new IllegalStateException("JWT token lifetime must be at least one second");
        }

        List<String> authorities = account.getRole() == null
                ? List.of()
                : List.of("ROLE_" + account.getRole().name());

        String value = Jwts.builder()
                .header().type("JWT").and()
                .subject(account.getEmail())
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(expiresAt))
                .id(UUID.randomUUID().toString())
                .claim("type", type)
                .claim("auth", authorities)
                .signWith(getSigningKey(), Jwts.SIG.HS256)
                .compact();

        return new GeneratedToken(value, expiresAt);
    }

    public Claims validateAccessToken(String token) {
        return validateToken(token, ACCESS_TYPE);
    }

    public Claims validateRefreshToken(String token) {
        return validateToken(token, REFRESH_TYPE);
    }

    private Claims validateToken(String token, String expectedType) {
        if (token == null || token.isBlank()) {
            throw new JwtException("JWT must not be empty");
        }

        Jws<Claims> parsed = Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token);

        if (!"HS256".equals(parsed.getHeader().getAlgorithm())) {
            throw new JwtException("Unexpected JWT signing algorithm");
        }

        Claims claims = parsed.getPayload();
        if (claims.getSubject() == null || claims.getSubject().isBlank()
                || claims.getIssuedAt() == null
                || claims.getExpiration() == null
                || claims.getId() == null || claims.getId().isBlank()
                || !expectedType.equals(claims.get("type", String.class))) {
            throw new JwtException("JWT is missing required claims or has an unexpected type");
        }
        if (ACCESS_TYPE.equals(expectedType)) {
            Object auth = claims.get("auth");
            if (!(auth instanceof List<?> authorities)
                    || authorities.stream().anyMatch(value -> !(value instanceof String))) {
                throw new JwtException("Access token has no valid auth claim");
            }
        }
        return claims;
    }

    public Authentication getAccessAuthentication(String token) {
        Claims claims = validateAccessToken(token);
        UserDetails userDetails = userDetailsService.loadUserByUsername(claims.getSubject());
        if (!userDetails.isEnabled()) {
            throw new DisabledException("Account is disabled");
        }
        if (!userDetails.isAccountNonLocked()) {
            throw new LockedException("Account is locked");
        }
        return new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
    }

    private SecretKey getSigningKey() {
        try {
            return Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret));
        } catch (RuntimeException exception) {
            throw new IllegalStateException("JWT_SECRET must be Base64-encoded and contain at least 32 random bytes", exception);
        }
    }

    public record GeneratedToken(String value, Instant expiresAt) {
    }
}
