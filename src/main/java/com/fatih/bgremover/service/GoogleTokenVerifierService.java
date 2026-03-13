package com.fatih.bgremover.service;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSVerifier;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.fatih.bgremover.config.AppProperties;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Service
public class GoogleTokenVerifierService {
    private static final URI GOOGLE_JWKS_URI = URI.create("https://www.googleapis.com/oauth2/v3/certs");
    private static final Set<String> VALID_ISSUERS = Set.of("https://accounts.google.com", "accounts.google.com");
    private static final Pattern CACHE_CONTROL_MAX_AGE = Pattern.compile("max-age=(\\d+)");

    private record JwkCache(JWKSet keySet, Instant expiresAt) {}

    private final AppProperties appProperties;
    private final HttpClient httpClient;
    private volatile JwkCache jwkCache = new JwkCache(new JWKSet(List.of()), Instant.EPOCH);

    public record GoogleIdentity(String sub, String email, String name, boolean emailVerified, long exp) {}

    public GoogleTokenVerifierService(AppProperties appProperties) {
        this.appProperties = appProperties;
        this.httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4))
            .build();
    }

    public GoogleIdentity verify(String idToken) {
        if (idToken == null || idToken.length() < 20) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Google token is invalid.");
        }
        String configuredClientId = safeClaim(appProperties.getGoogleClientId());
        if (configuredClientId.isBlank() || configuredClientId.startsWith("replace_")) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Google OAuth is not configured.");
        }

        SignedJWT signedJWT;
        try {
            signedJWT = SignedJWT.parse(idToken);
        } catch (ParseException ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google token parsing failed.");
        }
        if (!JWSAlgorithm.RS256.equals(signedJWT.getHeader().getAlgorithm())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google token algorithm is invalid.");
        }

        verifySignature(signedJWT);
        JWTClaimsSet claims = claimsOf(signedJWT);
        String sub = safeClaim(claims.getSubject());
        String email = safeClaim(claims.getClaim("email"));
        if (sub.isBlank() || email.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google token claims are incomplete.");
        }

        List<String> audience = claims.getAudience();
        if (audience == null || !audience.contains(configuredClientId)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google client mismatch.");
        }

        String issuer = safeClaim(claims.getIssuer());
        if (!VALID_ISSUERS.contains(issuer)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google issuer is invalid.");
        }

        Instant now = Instant.now();
        Instant exp = claimInstant(claims.getExpirationTime());
        if (exp == null || exp.isBefore(now.minusSeconds(30))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google token expired.");
        }
        Instant issuedAt = claimInstant(claims.getIssueTime());
        if (issuedAt != null && issuedAt.isAfter(now.plusSeconds(120))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google token iat is invalid.");
        }

        boolean emailVerified = claimBoolean(claims.getClaim("email_verified"));
        if (!emailVerified) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google email is not verified.");
        }
        String name = safeClaim(claims.getClaim("name"));
        if (name.isBlank()) {
            name = email;
        }

        return new GoogleIdentity(
            sub,
            email,
            name,
            emailVerified,
            exp.getEpochSecond()
        );
    }

    private void verifySignature(SignedJWT signedJWT) {
        String kid = signedJWT.getHeader().getKeyID();
        if (kid == null || kid.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google token key id is missing.");
        }
        RSAKey rsaKey = resolveSigningKey(kid);
        try {
            JWSVerifier verifier = new RSASSAVerifier(rsaKey.toRSAPublicKey());
            if (!signedJWT.verify(verifier)) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google token signature is invalid.");
            }
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google token verification failed.");
        }
    }

    private JWTClaimsSet claimsOf(SignedJWT signedJWT) {
        try {
            return signedJWT.getJWTClaimsSet();
        } catch (ParseException ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google token claims parsing failed.");
        }
    }

    private RSAKey resolveSigningKey(String kid) {
        JWK jwk = currentJwkSet(false).getKeyByKeyId(kid);
        if (jwk == null) {
            jwk = currentJwkSet(true).getKeyByKeyId(kid);
        }
        if (!(jwk instanceof RSAKey rsaKey)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google signing key is missing.");
        }
        return rsaKey;
    }

    private JWKSet currentJwkSet(boolean forceRefresh) {
        Instant now = Instant.now();
        JwkCache snapshot = jwkCache;
        if (!forceRefresh && snapshot != null && now.isBefore(snapshot.expiresAt())) {
            return snapshot.keySet();
        }
        synchronized (this) {
            snapshot = jwkCache;
            if (!forceRefresh && snapshot != null && now.isBefore(snapshot.expiresAt())) {
                return snapshot.keySet();
            }
            HttpResponse<String> response = fetchGoogleJwks();
            JWKSet parsed = parseJwkSet(response.body());
            long maxAgeSec = cacheMaxAgeSec(response.headers().firstValue("Cache-Control").orElse(""));
            Instant expiresAt = Instant.now().plusSeconds(maxAgeSec);
            jwkCache = new JwkCache(parsed, expiresAt.minusSeconds(Math.min(5L, maxAgeSec / 10L)));
            return parsed;
        }
    }

    private HttpResponse<String> fetchGoogleJwks() {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                .uri(GOOGLE_JWKS_URI)
                .timeout(Duration.ofSeconds(5))
                .header("Accept", "application/json")
                .GET()
                .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Cannot fetch Google signing keys.");
            }
            return response;
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google signing keys are unavailable.");
        }
    }

    private JWKSet parseJwkSet(String body) {
        try {
            return JWKSet.parse(body);
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google signing keys are invalid.");
        }
    }

    private long cacheMaxAgeSec(String cacheControl) {
        Matcher matcher = CACHE_CONTROL_MAX_AGE.matcher(Objects.toString(cacheControl, ""));
        if (!matcher.find()) {
            return 300L;
        }
        try {
            long parsed = Long.parseLong(matcher.group(1));
            return Math.max(60L, Math.min(3600L, parsed));
        } catch (NumberFormatException ex) {
            return 300L;
        }
    }

    private Instant claimInstant(java.util.Date value) {
        return value == null ? null : value.toInstant();
    }

    private boolean claimBoolean(Object value) {
        if (value instanceof Boolean bool) {
            return bool;
        }
        return "true".equalsIgnoreCase(safeClaim(value));
    }

    private String safeClaim(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}
