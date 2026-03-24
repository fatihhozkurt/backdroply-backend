package com.fatih.bgremover.service;

import com.fatih.bgremover.config.JwtService;
import com.fatih.bgremover.domain.UserAccount;
import com.fatih.bgremover.repo.DeletedIdentityRepository;
import com.fatih.bgremover.repo.UserAccountRepository;
import io.jsonwebtoken.Claims;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
    public record LoginResult(String token, UserAccount user) {}

    private final GoogleTokenVerifierService googleTokenVerifierService;
    private final UserAccountRepository userAccountRepository;
    private final DeletedIdentityRepository deletedIdentityRepository;
    private final RuntimeSettingsService runtimeSettingsService;
    private final IdentityHashService identityHashService;
    private final JwtService jwtService;
    private final UserService userService;

    public AuthService(
        GoogleTokenVerifierService googleTokenVerifierService,
        UserAccountRepository userAccountRepository,
        DeletedIdentityRepository deletedIdentityRepository,
        RuntimeSettingsService runtimeSettingsService,
        IdentityHashService identityHashService,
        JwtService jwtService,
        UserService userService
    ) {
        this.googleTokenVerifierService = googleTokenVerifierService;
        this.userAccountRepository = userAccountRepository;
        this.deletedIdentityRepository = deletedIdentityRepository;
        this.runtimeSettingsService = runtimeSettingsService;
        this.identityHashService = identityHashService;
        this.jwtService = jwtService;
        this.userService = userService;
    }

    @Transactional
    public LoginResult loginWithGoogle(String idToken, String language) {
        var identity = googleTokenVerifierService.verify(idToken);
        String googleSubHash = identityHashService.hashGoogleSub(identity.sub());
        UserAccount user = userAccountRepository.findByGoogleSubHash(googleSubHash)
            .or(() -> userAccountRepository.findByGoogleSub(identity.sub()))
            .orElseGet(UserAccount::new);
        boolean isNew = user.getId() == null;
        if (isNew) {
            boolean wasDeletedBefore = deletedIdentityRepository.existsByGoogleSubHash(googleSubHash);
            int defaultTokens = runtimeSettingsService.intValue(RuntimeSettingsService.KEY_DEFAULT_USER_TOKENS);
            user.setTokenBalance(wasDeletedBefore ? 0 : defaultTokens);
        }
        user.setGoogleSubHash(googleSubHash);
        // Legacy plaintext google_sub column is kept only for backward compatibility.
        user.setGoogleSub(null);
        user.setEmail(identity.email());
        user.setFullName(identity.name());
        user.setLanguage((language == null || language.isBlank()) ? "tr" : language);
        user.setLastLoginAt(Instant.now());
        user = userAccountRepository.save(user);
        String token = jwtService.issueToken(user.getId(), user.getEmail(), user.getFullName(), user.getTokenVersion());
        return new LoginResult(token, user);
    }

    @Transactional
    public void revokeAccessToken(String token) {
        if (token == null || token.isBlank()) {
            return;
        }
        try {
            Claims claims = jwtService.parse(token);
            Long userId = Long.parseLong(claims.getSubject());
            userService.rotateTokenVersion(userId);
        } catch (Exception ignored) {
            // Ignore invalid/expired tokens on logout requests.
        }
    }
}
