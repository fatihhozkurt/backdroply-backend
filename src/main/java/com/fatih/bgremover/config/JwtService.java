package com.fatih.bgremover.config;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Component;

@Component
public class JwtService {
    private final AppProperties appProperties;
    private final SecretKey key;

    public JwtService(AppProperties appProperties) {
        this.appProperties = appProperties;
        this.key = Keys.hmacShaKeyFor(appProperties.getJwtSecret().getBytes(StandardCharsets.UTF_8));
    }

    public String issueToken(Long userId, String email, String fullName, int tokenVersion) {
        Instant now = Instant.now();
        Instant exp = now.plusSeconds(appProperties.getJwtExpiresMin() * 60L);
        return Jwts.builder()
            .subject(String.valueOf(userId))
            .claim("email", email)
            .claim("name", fullName)
            .claim("tv", tokenVersion)
            .issuedAt(Date.from(now))
            .expiration(Date.from(exp))
            .signWith(key)
            .compact();
    }

    public Claims parse(String token) {
        return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
    }
}
