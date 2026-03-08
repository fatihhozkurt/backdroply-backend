package com.fatih.bgremover.api;

import com.fatih.bgremover.config.CurrentUser;
import com.fatih.bgremover.domain.JobRecord;
import com.fatih.bgremover.service.AccountService;
import com.fatih.bgremover.service.MediaService;
import com.fatih.bgremover.service.UserService;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.ResponseStatus;

@RestController
@RequestMapping("/api/v1/users")
public class UserController {
    public record UserMeResponse(Long id, String name, String email, int tokens, String language) {}
    public record JobHistoryItem(
        Long id,
        String mediaType,
        String inputName,
        String outputName,
        String quality,
        String status,
        Integer qcSuspectFrames,
        String createdAt
    ) {}
    public record AccountDeleteResponse(String message, String reLoginBehavior) {}

    private final UserService userService;
    private final MediaService mediaService;
    private final AccountService accountService;

    public UserController(UserService userService, MediaService mediaService, AccountService accountService) {
        this.userService = userService;
        this.mediaService = mediaService;
        this.accountService = accountService;
    }

    @GetMapping("/me")
    public UserMeResponse me(Authentication authentication) {
        CurrentUser principal = userService.currentPrincipal(authentication);
        var user = userService.requireUser(principal.getUserId());
        return new UserMeResponse(user.getId(), user.getFullName(), user.getEmail(), user.getTokenBalance(), user.getLanguage());
    }

    @GetMapping("/history")
    public List<JobHistoryItem> history(Authentication authentication) {
        CurrentUser principal = userService.currentPrincipal(authentication);
        var user = userService.requireUser(principal.getUserId());
        return mediaService.history(user).stream().map(UserController::mapHistory).toList();
    }

    @DeleteMapping("/me")
    @ResponseStatus(HttpStatus.OK)
    public AccountDeleteResponse deleteMe(Authentication authentication) {
        CurrentUser principal = userService.currentPrincipal(authentication);
        var user = userService.requireUser(principal.getUserId());
        accountService.deleteAccount(user);
        return new AccountDeleteResponse(
            "Hesap silindi.",
            "Ayni Google hesabi ile tekrar giris yaparsan yeni hesap acilir ama otomatik bonus token verilmez."
        );
    }

    private static JobHistoryItem mapHistory(JobRecord job) {
        return new JobHistoryItem(
            job.getId(),
            job.getMediaType().name().toLowerCase(),
            job.getInputName(),
            job.getOutputName(),
            job.getQuality(),
            job.getStatus().name().toLowerCase(),
            job.getQcSuspectFrames(),
            job.getCreatedAt().toString()
        );
    }
}
