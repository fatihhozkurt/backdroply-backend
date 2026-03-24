package com.fatih.bgremover.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.fatih.bgremover.config.AppProperties;
import com.fatih.bgremover.config.JwtService;
import com.fatih.bgremover.domain.UserAccount;
import com.fatih.bgremover.repo.DeletedIdentityRepository;
import com.fatih.bgremover.repo.UserAccountRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {
    @Mock
    private GoogleTokenVerifierService googleTokenVerifierService;
    @Mock
    private UserAccountRepository userAccountRepository;
    @Mock
    private DeletedIdentityRepository deletedIdentityRepository;
    @Mock
    private JwtService jwtService;
    @Mock
    private UserService userService;
    @Mock
    private RuntimeSettingsService runtimeSettingsService;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        AppProperties appProperties = new AppProperties();
        AppProperties.Defaults defaults = new AppProperties.Defaults();
        defaults.setUserTokens(5);
        appProperties.setDefaults(defaults);
        AppProperties.Privacy privacy = new AppProperties.Privacy();
        privacy.setDeletionPepper("pepper123");
        appProperties.setPrivacy(privacy);
        IdentityHashService identityHashService = new IdentityHashService(appProperties);
        when(runtimeSettingsService.intValue(RuntimeSettingsService.KEY_DEFAULT_USER_TOKENS)).thenReturn(5);
        authService = new AuthService(
            googleTokenVerifierService,
            userAccountRepository,
            deletedIdentityRepository,
            runtimeSettingsService,
            identityHashService,
            jwtService,
            userService
        );
    }

    @Test
    void loginWithGoogle_deletedIdentity_doesNotGrantFreeTokens() {
        var identity = new GoogleTokenVerifierService.GoogleIdentity(
            "sub_deleted",
            "deleted@example.com",
            "Deleted User",
            true,
            Instant.now().plusSeconds(3600).getEpochSecond()
        );
        when(googleTokenVerifierService.verify(anyString())).thenReturn(identity);
        when(userAccountRepository.findByGoogleSubHash(anyString())).thenReturn(Optional.empty());
        when(userAccountRepository.findByGoogleSub("sub_deleted")).thenReturn(Optional.empty());
        when(deletedIdentityRepository.existsByGoogleSubHash(anyString())).thenReturn(true);
        when(userAccountRepository.save(any(UserAccount.class))).thenAnswer(invocation -> {
            UserAccount user = invocation.getArgument(0);
            ReflectionTestUtils.setField(user, "id", 7L);
            return user;
        });
        when(jwtService.issueToken(any(), anyString(), anyString(), anyInt())).thenReturn("jwt");

        AuthService.LoginResult result = authService.loginWithGoogle("valid_google_token_123456789012345", "tr");

        assertNotNull(result);
        assertEquals(0, result.user().getTokenBalance());
        assertNotNull(result.user().getGoogleSubHash());
        assertEquals("jwt", result.token());
    }

    @Test
    void loginWithGoogle_newIdentity_getsDefaultTokens() {
        var identity = new GoogleTokenVerifierService.GoogleIdentity(
            "sub_new",
            "new@example.com",
            "New User",
            true,
            Instant.now().plusSeconds(3600).getEpochSecond()
        );
        when(googleTokenVerifierService.verify(anyString())).thenReturn(identity);
        when(userAccountRepository.findByGoogleSubHash(anyString())).thenReturn(Optional.empty());
        when(userAccountRepository.findByGoogleSub("sub_new")).thenReturn(Optional.empty());
        when(deletedIdentityRepository.existsByGoogleSubHash(anyString())).thenReturn(false);
        when(userAccountRepository.save(any(UserAccount.class))).thenAnswer(invocation -> {
            UserAccount user = invocation.getArgument(0);
            ReflectionTestUtils.setField(user, "id", 8L);
            return user;
        });
        when(jwtService.issueToken(any(), anyString(), anyString(), anyInt())).thenReturn("jwt");

        AuthService.LoginResult result = authService.loginWithGoogle("valid_google_token_123456789012345", "tr");

        assertNotNull(result);
        assertEquals(5, result.user().getTokenBalance());
        assertNotNull(result.user().getGoogleSubHash());
    }
}
