package com.talentsync.common;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Set;
import java.util.UUID;

/** Issues and verifies the shared TalentSync bearer token format. */
public class JwtService {
    private static final String ISSUER = "talentsync-auth";
    private static final Set<String> ROLES = Set.of("CANDIDATE", "RECRUITER");

    private final SecretKey key;
    private final long ttlSeconds;

    public JwtService(String secret, long ttlSeconds) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalArgumentException("JWT_SECRET must contain at least 32 characters");
        }
        if (ttlSeconds < 1) {
            throw new IllegalArgumentException("JWT token lifetime must be positive");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.ttlSeconds = ttlSeconds;
    }

    public String issue(String subject, String role) {
        if (subject == null || subject.isBlank()) {
            throw new IllegalArgumentException("Token subject is required");
        }
        if (role == null || !ROLES.contains(role)) {
            throw new IllegalArgumentException("Token role must be CANDIDATE or RECRUITER");
        }

        Instant now = Instant.now();
        return Jwts.builder()
                .issuer(ISSUER)
                .subject(subject.trim())
                .id(UUID.randomUUID().toString())
                .claim("role", role)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(ttlSeconds)))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    public Claims verify(String token) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("Bearer token is required");
        }
        Jws<Claims> signed = Jwts.parser()
                .verifyWith(key)
                .requireIssuer(ISSUER)
                .build()
                .parseSignedClaims(token);
        Claims claims = signed.getPayload();
        String role = claims.get("role", String.class);
        if (claims.getSubject() == null || claims.getSubject().isBlank()
                || role == null || !ROLES.contains(role)
                || claims.getId() == null || claims.getIssuedAt() == null) {
            throw new IllegalArgumentException("Token is missing required TalentSync claims");
        }
        return claims;
    }
}
