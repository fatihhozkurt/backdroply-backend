package com.fatih.bgremover.service;

import com.fatih.bgremover.config.CurrentUser;
import com.fatih.bgremover.domain.UserAccount;
import com.fatih.bgremover.repo.UserAccountRepository;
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
}
