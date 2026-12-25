package com.ewa.security;

import com.ewa.config.AppProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Date;

@Component
public class JwtTokenProvider {

    private final SecretKey secretKey;
    private final long expirationMs;

    public JwtTokenProvider(AppProperties appProperties) {
        String rawSecret = appProperties.getSecurity().getJwtSecret();
        this.secretKey = Keys.hmacShaKeyFor(derive256BitKey(rawSecret));
        this.expirationMs = appProperties.getSecurity().getJwtExpirationMs();
    }

    public String generateToken(AuthenticatedUser user) {
        Instant now = Instant.now();
        Instant expiry = now.plusMillis(expirationMs);
        return Jwts.builder()
                .subject(user.username())
                .claim("uid", user.userId())
                .claim("orgId", user.organizationId())
                .claim("role", user.role())
                .claim("displayName", user.displayName())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .signWith(secretKey)
                .compact();
    }

    public AuthenticatedUser parseToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        return new AuthenticatedUser(
                claims.get("uid", String.class),
                claims.get("orgId", String.class),
                claims.getSubject(),
                claims.get("displayName", String.class),
                claims.get("role", String.class)
        );
    }

    public long getExpirationSeconds() {
        return expirationMs / 1000L;
    }

    private byte[] derive256BitKey(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return md.digest(raw.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
