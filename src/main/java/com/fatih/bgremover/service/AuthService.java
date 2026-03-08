package com.fatih.bgremover.service;

import com.fatih.bgremover.config.AppProperties;
import com.fatih.bgremover.config.JwtService;
import com.fatih.bgremover.domain.UserAccount;
import com.fatih.bgremover.repo.DeletedIdentityRepository;
import com.fatih.bgremover.repo.UserAccountRepository;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
    public record LoginResult(String token, UserAccount user) {}

    private final GoogleTokenVerifierService googleTokenVerifierService;
    private final UserAccountRepository userAccountRepository;
    private final DeletedIdentityRepository deletedIdentityRepository;
    private final AppProperties appProperties;
    private final IdentityHashService identityHashService;
    private final JwtService jwtService;

    public AuthService(
        GoogleTokenVerifierService googleTokenVerifierService,
        UserAccountRepository userAccountRepository,
        DeletedIdentityRepository deletedIdentityRepository,
        AppProperties appProperties,
        IdentityHashService identityHashService,
        JwtService jwtService
    ) {
        this.googleTokenVerifierService = googleTokenVerifierService;
        this.userAccountRepository = userAccountRepository;
        this.deletedIdentityRepository = deletedIdentityRepository;
        this.appProperties = appProperties;
        this.identityHashService = identityHashService;
        this.jwtService = jwtService;
    }

    @Transactional
    public LoginResult loginWithGoogle(String idToken, String language) {
        var identity = googleTokenVerifierService.verify(idToken);
        UserAccount user = userAccountRepository.findByGoogleSub(identity.sub()).orElseGet(UserAccount::new);
        boolean isNew = user.getId() == null;
        if (isNew) {
            user.setGoogleSub(identity.sub());
            String hashedSub = identityHashService.hashGoogleSub(identity.sub());
            boolean wasDeletedBefore = deletedIdentityRepository.existsByGoogleSubHash(hashedSub);
            user.setTokenBalance(wasDeletedBefore ? 0 : appProperties.getDefaults().getUserTokens());
        }
        user.setEmail(identity.email());
        user.setFullName(identity.name());
        user.setLanguage((language == null || language.isBlank()) ? "tr" : language);
        user.setLastLoginAt(Instant.now());
        user = userAccountRepository.save(user);
        String token = jwtService.issueToken(user.getId(), user.getEmail(), user.getFullName());
        return new LoginResult(token, user);
    }
}
