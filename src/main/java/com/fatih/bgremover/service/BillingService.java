package com.fatih.bgremover.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fatih.bgremover.config.AppProperties;
import com.fatih.bgremover.domain.PurchaseRequest;
import com.fatih.bgremover.domain.PurchaseStatus;
import com.fatih.bgremover.domain.UserAccount;
import com.fatih.bgremover.domain.WebhookEventLog;
import com.fatih.bgremover.repo.PurchaseRequestRepository;
import com.fatih.bgremover.repo.WebhookEventLogRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.dao.DataIntegrityViolationException;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class BillingService {
    private static final Logger log = LoggerFactory.getLogger(BillingService.class);

    public record Pack(
        String code,
        String labelTr,
        String labelEn,
        int tokens,
        BigDecimal amountTry,
        int durationDays,
        boolean watermarkFree,
        boolean popular
    ) {}
    public record PurchaseIntentResult(Long requestId, String checkoutUrl, int currentTokens) {}

    private final AppProperties appProperties;
    private final PurchaseRequestRepository purchaseRequestRepository;
    private final WebhookEventLogRepository webhookEventLogRepository;
    private final UserService userService;
    private final JavaMailSender mailSender;
    private final ObjectMapper objectMapper;
    private final ConcurrentMap<String, Long> webhookReplayWindow = new ConcurrentHashMap<>();

    public BillingService(
        AppProperties appProperties,
        PurchaseRequestRepository purchaseRequestRepository,
        WebhookEventLogRepository webhookEventLogRepository,
        UserService userService,
        JavaMailSender mailSender,
        ObjectMapper objectMapper
    ) {
        this.appProperties = appProperties;
        this.purchaseRequestRepository = purchaseRequestRepository;
        this.webhookEventLogRepository = webhookEventLogRepository;
        this.userService = userService;
        this.mailSender = mailSender;
        this.objectMapper = objectMapper;
    }

    public List<Pack> catalog() {
        return List.of(
            toPack(appProperties.getPayment().getStarterMonthly()),
            toPack(appProperties.getPayment().getProMonthly()),
            toPack(appProperties.getPayment().getProYearly())
        );
    }

    public Pack resolvePack(String code) {
        return catalog().stream()
            .filter(pack -> pack.code().equalsIgnoreCase(code))
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown pack code."));
    }

    @Transactional
    public PurchaseIntentResult createIntent(UserAccount user, String packCode) {
        ensurePaymentProviderConfigured();
        Pack pack = resolvePack(packCode);
        PurchaseRequest req = new PurchaseRequest();
        req.setUser(user);
        req.setPackCode(pack.code());
        req.setStatus(PurchaseStatus.PENDING);
        req.setAmountTry(pack.amountTry());
        req.setTokenAmount(pack.tokens());
        req.setProviderReference("cc_" + user.getId() + "_" + UUID.randomUUID().toString().replace("-", ""));
        req = purchaseRequestRepository.save(req);

        String checkoutUrl = buildCheckoutUrl(req);
        return new PurchaseIntentResult(req.getId(), checkoutUrl, user.getTokenBalance());
    }

    @Transactional
    public void handleWebhook(String rawPayload, String signature, String timestampHeader) {
        if (rawPayload == null || rawPayload.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Webhook payload is empty.");
        }
        String normalizedSignature = normalizeSignature(signature);
        long timestamp = parseTimestamp(timestampHeader);
        validateTimestampWindow(timestamp);
        String expected = signPayload(timestamp + "." + rawPayload);
        if (!safeEquals(expected, normalizedSignature)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid webhook signature.");
        }
        if (!registerReplayGuard(timestamp, normalizedSignature)) {
            return;
        }

        JsonNode payload;
        try {
            payload = objectMapper.readTree(rawPayload);
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Webhook payload is invalid JSON.");
        }

        String providerRef = payload.path("providerReference").asText("");
        String status = payload.path("status").asText("failed").toLowerCase(Locale.ROOT);
        if (providerRef.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "providerReference is required.");
        }
        String eventId = resolveWebhookEventId(payload, rawPayload, providerRef);
        if (!registerWebhookEvent(eventId, providerRef, rawPayload)) {
            return;
        }

        PurchaseRequest req = purchaseRequestRepository.findByProviderReference(providerRef)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Purchase not found."));
        boolean isPaidStatus = "paid".equals(status);
        validateWebhookAgainstPurchase(payload, req, isPaidStatus);

        if (!"paid".equals(status)) {
            if (req.getStatus() == PurchaseStatus.PENDING) {
                req.setStatus(PurchaseStatus.FAILED);
                purchaseRequestRepository.save(req);
            }
            return;
        }
        if (req.getStatus() == PurchaseStatus.PAID) {
            return;
        }
        int transitioned = purchaseRequestRepository.transitionStatusIfCurrent(
            req.getId(),
            PurchaseStatus.PENDING,
            PurchaseStatus.PAID
        );
        if (transitioned == 0) {
            return;
        }
        req.setStatus(PurchaseStatus.PAID);
        UserAccount user = req.getUser();
        userService.addTokens(user, req.getTokenAmount());
        Pack plan = resolvePackOrNull(req.getPackCode());
        if (plan != null && plan.watermarkFree() && plan.durationDays() > 0) {
            userService.extendProAccess(user, plan.durationDays());
        }
        sendReceiptEmail(user, req);
    }

    private String signPayload(String payload) {
        try {
            Mac hmac = Mac.getInstance("HmacSHA256");
            hmac.init(new SecretKeySpec(appProperties.getPayment().getWebhookSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(hmac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Webhook signature failure.");
        }
    }

    private String normalizeSignature(String signature) {
        if (signature == null) {
            return "";
        }
        String raw = signature.trim();
        if (raw.contains(",")) {
            for (String part : raw.split(",")) {
                String p = part.trim();
                if (p.startsWith("v1=") && p.length() > 3) {
                    return p.substring(3);
                }
            }
        }
        if (raw.startsWith("v1=") && raw.length() > 3) {
            return raw.substring(3);
        }
        return raw;
    }

    private long parseTimestamp(String timestampHeader) {
        if (timestampHeader == null || timestampHeader.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Missing webhook timestamp.");
        }
        try {
            long parsed = Long.parseLong(timestampHeader.trim());
            // If milliseconds are provided convert to epoch seconds.
            return parsed > 100_000_000_000L ? parsed / 1000L : parsed;
        } catch (NumberFormatException ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid webhook timestamp.");
        }
    }

    private void validateTimestampWindow(long timestamp) {
        long now = Instant.now().getEpochSecond();
        long tolerance = Math.max(30L, appProperties.getPayment().getWebhookToleranceSec());
        if (Math.abs(now - timestamp) > tolerance) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Webhook timestamp is outside the allowed window.");
        }
    }

    private boolean registerReplayGuard(long timestamp, String signature) {
        cleanupReplayWindow();
        String replayKey = timestamp + ":" + signature;
        Long existing = webhookReplayWindow.putIfAbsent(replayKey, Instant.now().getEpochSecond());
        return existing == null;
    }

    private void cleanupReplayWindow() {
        long now = Instant.now().getEpochSecond();
        long retention = Math.max(120L, appProperties.getPayment().getWebhookToleranceSec() * 2L);
        webhookReplayWindow.entrySet().removeIf(e -> now - e.getValue() > retention);
    }

    private String resolveWebhookEventId(JsonNode payload, String rawPayload, String providerReference) {
        String[] keys = {"eventId", "event_id", "id", "webhookId", "paymentId", "payment_id"};
        for (String key : keys) {
            String value = payload.path(key).asText("");
            if (!value.isBlank()) {
                return value.trim();
            }
        }
        return "sha256:" + payloadSha256(providerReference + "|" + rawPayload);
    }

    private boolean registerWebhookEvent(String eventId, String providerReference, String rawPayload) {
        WebhookEventLog logEntry = new WebhookEventLog();
        logEntry.setEventId(eventId);
        logEntry.setProviderReference(providerReference);
        logEntry.setPayloadSha256(payloadSha256(rawPayload));
        try {
            webhookEventLogRepository.save(logEntry);
            return true;
        } catch (DataIntegrityViolationException ex) {
            log.info("Duplicate webhook event ignored. eventId={}", eventId);
            return false;
        }
    }

    private void validateWebhookAgainstPurchase(JsonNode payload, PurchaseRequest req, boolean requireFinancialClaims) {
        String currency = payload.path("currency").asText("");
        if (requireFinancialClaims && currency.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "currency is required.");
        }
        if (!currency.isBlank() && !"TRY".equalsIgnoreCase(currency)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Currency mismatch.");
        }

        String tokenAmountRaw = payload.path("tokenAmount").asText("");
        if (requireFinancialClaims && tokenAmountRaw.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "tokenAmount is required.");
        }
        if (!tokenAmountRaw.isBlank()) {
            int payloadTokenAmount = parsePositiveInt(tokenAmountRaw, "tokenAmount");
            if (payloadTokenAmount != req.getTokenAmount()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "tokenAmount mismatch.");
            }
        }

        String amountTryRaw = payload.path("amountTry").asText("");
        if (requireFinancialClaims && amountTryRaw.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "amountTry is required.");
        }
        if (!amountTryRaw.isBlank()) {
            BigDecimal payloadAmount;
            try {
                payloadAmount = new BigDecimal(amountTryRaw).setScale(2, RoundingMode.HALF_UP);
            } catch (Exception ex) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "amountTry is invalid.");
            }
            BigDecimal expected = req.getAmountTry().setScale(2, RoundingMode.HALF_UP);
            if (payloadAmount.compareTo(expected) != 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "amountTry mismatch.");
            }
        }
    }

    private int parsePositiveInt(String value, String fieldName) {
        try {
            int parsed = Integer.parseInt(value.trim());
            if (parsed <= 0) {
                throw new NumberFormatException("non-positive");
            }
            return parsed;
        } catch (NumberFormatException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, fieldName + " is invalid.");
        }
    }

    private String payloadSha256(String payload) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Webhook hashing failure.");
        }
    }

    private boolean safeEquals(String expected, String provided) {
        byte[] left = expected.getBytes(StandardCharsets.UTF_8);
        byte[] right = provided.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(left, right);
    }

    private String buildCheckoutUrl(PurchaseRequest req) {
        String base = appProperties.getPayment().getProviderBaseUrl();
        if (base == null || base.isBlank()) {
            return "/billing/checkout?requestId=" + req.getId();
        }
        String normalizedBase = base.replaceAll("/+$", "");
        String ref = URLEncoder.encode(req.getProviderReference(), StandardCharsets.UTF_8);
        return normalizedBase + "/checkout?providerReference=" + ref;
    }

    private void ensurePaymentProviderConfigured() {
        String apiKey = appProperties.getPayment().getProviderApiKey();
        String secretKey = appProperties.getPayment().getProviderSecretKey();
        String webhookSecret = appProperties.getPayment().getWebhookSecret();
        boolean missingCredentials = apiKey == null || apiKey.isBlank() || secretKey == null || secretKey.isBlank();
        boolean weakWebhookSecret = webhookSecret == null
            || webhookSecret.isBlank()
            || webhookSecret.startsWith("replace_")
            || webhookSecret.contains("change_me");
        if (missingCredentials || weakWebhookSecret) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Payment provider is not configured.");
        }
    }

    private Pack resolvePackOrNull(String code) {
        return catalog().stream()
            .filter(pack -> pack.code().equalsIgnoreCase(code))
            .findFirst()
            .orElse(null);
    }

    private Pack toPack(AppProperties.Payment.Plan plan) {
        if (plan == null || plan.getCode() == null || plan.getCode().isBlank()) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Billing plan configuration is invalid.");
        }
        if (plan.getTokens() <= 0) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Billing plan token amount must be positive.");
        }
        BigDecimal amount = plan.getAmountTry() == null ? BigDecimal.ZERO : plan.getAmountTry().setScale(2, RoundingMode.HALF_UP);
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Billing plan amount must be positive.");
        }
        return new Pack(
            plan.getCode().trim(),
            plan.getLabelTr() == null ? plan.getCode() : plan.getLabelTr().trim(),
            plan.getLabelEn() == null ? plan.getCode() : plan.getLabelEn().trim(),
            plan.getTokens(),
            amount,
            Math.max(0, plan.getDurationDays()),
            plan.isWatermarkFree(),
            plan.isPopular()
        );
    }

    private void sendReceiptEmail(UserAccount user, PurchaseRequest req) {
        if (mailSender instanceof JavaMailSenderImpl impl && (impl.getHost() == null || impl.getHost().isBlank())) {
            return;
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(appProperties.getMail().getFrom());
            message.setTo(user.getEmail());
            message.setSubject("Backdroply odeme dekontu");
            message.setText(
                "Merhaba " + user.getFullName() + ",\n\n" +
                "Odeme alindi.\n" +
                "Paket: " + req.getPackCode() + "\n" +
                "Token: " + req.getTokenAmount() + "\n" +
                "Tutar (TRY): " + req.getAmountTry() + "\n" +
                "Referans: " + req.getProviderReference() + "\n\n" +
                "Not: Bu bir resmi e-fatura degil, odeme dekontudur."
            );
            mailSender.send(message);
        } catch (Exception ex) {
            log.warn("Receipt email send failed for purchaseId={}", req.getId(), ex);
            // Email errors are non-blocking for token crediting.
        }
    }
}
