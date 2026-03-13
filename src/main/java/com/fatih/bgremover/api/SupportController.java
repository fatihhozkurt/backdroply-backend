package com.fatih.bgremover.api;

import com.fatih.bgremover.config.AppProperties;
import com.fatih.bgremover.service.SupportService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/support")
@Validated
public class SupportController {
    public record PublicInfoResponse(
        String supportEmail,
        String kvkkEmail,
        String supportPhone,
        String supportKep,
        int responseSlaHours,
        String dataDeletionUrl
    ) {}

    public record ContactRequest(
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Size(max = 180) String subject,
        @NotBlank @Size(max = 5000) String message,
        @Size(max = 8) String language,
        @Size(max = 32) String source
    ) {}

    public record ContactResponse(String status, long ticketId, int responseSlaHours) {}

    private final SupportService supportService;
    private final AppProperties appProperties;

    public SupportController(SupportService supportService, AppProperties appProperties) {
        this.supportService = supportService;
        this.appProperties = appProperties;
    }

    @GetMapping("/public-info")
    public PublicInfoResponse publicInfo() {
        SupportService.PublicSupportInfo info = supportService.publicInfo();
        return new PublicInfoResponse(
            info.supportEmail(),
            info.kvkkEmail(),
            info.supportPhone(),
            info.supportKep(),
            info.responseSlaHours(),
            info.dataDeletionUrl()
        );
    }

    @PostMapping("/contact")
    public ContactResponse contact(@Valid @RequestBody ContactRequest req, HttpServletRequest request) {
        long ticketId = supportService.submit(
            new SupportService.ContactSubmission(
                req.name(),
                req.email(),
                req.subject(),
                req.message(),
                req.language(),
                req.source(),
                clientIp(request),
                userAgent(request)
            )
        );
        return new ContactResponse("received", ticketId, supportService.publicInfo().responseSlaHours());
    }

    private String clientIp(HttpServletRequest request) {
        if (appProperties.getRateLimit().isTrustForwardedFor()) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                String first = forwarded.split(",")[0].trim();
                if (!first.isBlank()) {
                    return first;
                }
            }
        }
        return request.getRemoteAddr();
    }

    private String userAgent(HttpServletRequest request) {
        String ua = request.getHeader("User-Agent");
        return ua == null ? "" : ua;
    }
}
