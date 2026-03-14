package com.fatih.bgremover.service;

import com.fatih.bgremover.config.CurrentUser;
import com.fatih.bgremover.domain.UserAccount;
import com.fatih.bgremover.repo.UserAccountRepository;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UserService {
    private final UserAccountRepository userAccountRepository;

    public UserService(UserAccountRepository userAccountRepository) {
        this.userAccountRepository = userAccountRepository;
    }

    public CurrentUser currentPrincipal(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof CurrentUser principal)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required.");
        }
        return principal;
    }

    public UserAccount requireUser(Long userId) {
        return userAccountRepository.findById(userId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found."));
    }

    public boolean tokenVersionMatches(Long userId, int tokenVersion) {
        return userAccountRepository.findTokenVersionById(userId)
            .map(version -> version == tokenVersion)
            .orElse(false);
    }

    @Transactional
    public void consumeTokens(UserAccount user, int amount) {
        int updated = userAccountRepository.consumeTokens(user.getId(), amount);
        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED, "Not enough tokens.");
        }
        user.setTokenBalance(Math.max(0, user.getTokenBalance() - amount));
    }

    @Transactional
    public void addTokens(UserAccount user, int amount) {
        userAccountRepository.addTokens(user.getId(), amount);
        user.setTokenBalance(user.getTokenBalance() + amount);
    }

    @Transactional
    public void addTokensByUserId(Long userId, int amount) {
        if (amount <= 0) {
            return;
        }
        userAccountRepository.addTokens(userId, amount);
    }

    @Transactional
    public void rotateTokenVersion(Long userId) {
        if (userId == null) {
            return;
        }
        userAccountRepository.incrementTokenVersion(userId);
    }

    @Transactional
    public void extendProAccess(UserAccount user, int durationDays) {
        if (durationDays <= 0) {
            return;
        }
        Instant base = user.getProUntil() != null && user.getProUntil().isAfter(Instant.now())
            ? user.getProUntil()
            : Instant.now();
        user.setProUntil(base.plusSeconds((long) durationDays * 24L * 60L * 60L));
        userAccountRepository.save(user);
    }

    public boolean hasProAccess(UserAccount user) {
        return user.getProUntil() != null && user.getProUntil().isAfter(Instant.now());
    }
}
