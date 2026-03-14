package com.fatih.bgremover.service;

import com.fatih.bgremover.domain.SupportRequest;
import com.fatih.bgremover.repo.SupportRequestRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Service;

@Service
public class SupportService {
    public record PublicSupportInfo(
        String supportEmail,
        String kvkkEmail,
        String supportPhone,
        String supportKep,
        int responseSlaHours,
        String dataDeletionUrl
    ) {}

    public record ContactSubmission(
        String name,
        String email,
        String subject,
        String message,
        String language,
        String source,
        String clientIp,
        String userAgent
    ) {}

    private final SupportRequestRepository supportRequestRepository;
    private final JavaMailSender mailSender;
    private final String supportEmail;
    private final String kvkkEmail;
    private final String supportPhone;
    private final String supportKep;
    private final int responseSlaHours;
    private final String dataDeletionUrl;
    private final String mailFrom;
    private final IdentityHashService identityHashService;

    public SupportService(
        SupportRequestRepository supportRequestRepository,
        JavaMailSender mailSender,
        @Value("${APP_SUPPORT_EMAIL:support@backdroply.app}") String supportEmail,
        @Value("${APP_SUPPORT_KVKK_EMAIL:kvkk@backdroply.app}") String kvkkEmail,
        @Value("${APP_SUPPORT_PHONE:}") String supportPhone,
        @Value("${APP_SUPPORT_KEP:}") String supportKep,
        @Value("${APP_SUPPORT_RESPONSE_SLA_HOURS:48}") int responseSlaHours,
        @Value("${APP_SUPPORT_DATA_DELETION_URL:/legal/privacy.html}") String dataDeletionUrl,
        @Value("${APP_MAIL_FROM:no-reply@backdroply.local}") String mailFrom,
        IdentityHashService identityHashService
    ) {
        this.supportRequestRepository = supportRequestRepository;
        this.mailSender = mailSender;
        this.supportEmail = normalizeEmail(supportEmail, "support@backdroply.app");
        this.kvkkEmail = normalizeEmail(kvkkEmail, this.supportEmail);
        this.supportPhone = trimToEmpty(supportPhone);
        this.supportKep = trimToEmpty(supportKep);
        this.responseSlaHours = Math.max(1, responseSlaHours);
        this.dataDeletionUrl = trimToEmpty(dataDeletionUrl);
        this.mailFrom = trimToEmpty(mailFrom);
        this.identityHashService = identityHashService;
    }

    public PublicSupportInfo publicInfo() {
        return new PublicSupportInfo(
            supportEmail,
            kvkkEmail,
            supportPhone,
            supportKep,
            responseSlaHours,
            dataDeletionUrl
        );
    }

    public long submit(ContactSubmission input) {
        String normalizedEmail = limit(input.email(), 255);
        SupportRequest row = new SupportRequest();
        row.setName(limit(input.name(), 120));
        row.setEmail(normalizedEmail);
        row.setEmailHash(identityHashService.hashEmail(normalizedEmail));
        row.setSubject(limit(input.subject(), 180));
        row.setMessage(limit(input.message(), 5000));
        row.setLanguage(normalizeLanguage(input.language()));
        row.setSource(limit(defaultIfBlank(input.source(), "web"), 32));
        row.setClientIp(limit(trimToEmpty(input.clientIp()), 64));
        row.setUserAgent(limit(trimToEmpty(input.userAgent()), 512));
        row.setStatus("received");
        SupportRequest saved = supportRequestRepository.save(row);

        sendSupportNotification(saved);
        return saved.getId();
    }

    private void sendSupportNotification(SupportRequest req) {
        if (!(mailSender instanceof JavaMailSenderImpl impl) || impl.getHost() == null || impl.getHost().isBlank()) {
            return;
        }
        try {
            SimpleMailMessage msg = new SimpleMailMessage();
            if (!mailFrom.isBlank()) {
                msg.setFrom(mailFrom);
            }
            msg.setTo(supportEmail);
            msg.setSubject("[Backdroply Support] #" + req.getId() + " " + sanitizeMailHeader(req.getSubject()));
            msg.setText(
                "Ticket ID: " + req.getId() + "\n"
                    + "Name: " + req.getName() + "\n"
                    + "Email: " + req.getEmail() + "\n"
                    + "Language: " + req.getLanguage() + "\n"
                    + "Source: " + req.getSource() + "\n"
                    + "IP: " + defaultIfBlank(req.getClientIp(), "-") + "\n"
                    + "User-Agent: " + defaultIfBlank(req.getUserAgent(), "-") + "\n\n"
                    + req.getMessage()
            );
            mailSender.send(msg);
        } catch (Exception ignored) {
            // Support form persistence must succeed even if mail transport fails.
        }
    }

    private String normalizeLanguage(String raw) {
        String val = trimToEmpty(raw).toLowerCase();
        return val.startsWith("en") ? "en" : "tr";
    }

    private String normalizeEmail(String raw, String fallback) {
        String value = trimToEmpty(raw);
        return value.isBlank() ? fallback : value;
    }

    private String limit(String value, int maxLen) {
        String v = trimToEmpty(value);
        return v.length() <= maxLen ? v : v.substring(0, maxLen);
    }

    private String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private String defaultIfBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private String sanitizeMailHeader(String value) {
        return trimToEmpty(value).replace('\r', ' ').replace('\n', ' ');
    }
}
