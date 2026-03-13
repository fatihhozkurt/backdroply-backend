package com.fatih.bgremover.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fatih.bgremover.config.AppProperties;
import com.fatih.bgremover.domain.PurchaseRequest;
import com.fatih.bgremover.domain.PurchaseStatus;
import com.fatih.bgremover.domain.UserAccount;
import com.fatih.bgremover.repo.PurchaseRequestRepository;
import com.fatih.bgremover.repo.WebhookEventLogRepository;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class BillingServiceTest {
    @Mock
    private PurchaseRequestRepository purchaseRequestRepository;
    @Mock
    private WebhookEventLogRepository webhookEventLogRepository;
    @Mock
    private UserService userService;
    @Mock
    private JavaMailSender mailSender;

    private AppProperties appProperties;
    private BillingService billingService;

    @BeforeEach
    void setUp() {
        appProperties = new AppProperties();
        AppProperties.Payment payment = new AppProperties.Payment();
        payment.setWebhookSecret("test_webhook_secret_123");
        payment.setWebhookToleranceSec(300);
        payment.setProviderBaseUrl("https://sandbox-api.iyzipay.com");
        payment.setProviderApiKey("sandbox_api_key");
        payment.setProviderSecretKey("sandbox_secret_key");
        appProperties.setPayment(payment);
        AppProperties.Mail mail = new AppProperties.Mail();
        mail.setFrom("no-reply@test.local");
        appProperties.setMail(mail);
        billingService = new BillingService(
            appProperties,
            purchaseRequestRepository,
            webhookEventLogRepository,
            userService,
            mailSender,
            new ObjectMapper()
        );
    }

    @Test
    void createIntent_returnsPendingRequestAndCheckoutUrl_whenProviderConfigured() {
        UserAccount user = new UserAccount();
        ReflectionTestUtils.setField(user, "id", 27L);
        user.setTokenBalance(5);

        when(purchaseRequestRepository.save(any(PurchaseRequest.class))).thenAnswer(invocation -> {
            PurchaseRequest req = invocation.getArgument(0);
            ReflectionTestUtils.setField(req, "id", 901L);
            if (req.getProviderReference() == null || req.getProviderReference().isBlank()) {
                req.setProviderReference("cc_27_" + UUID.randomUUID().toString().replace("-", ""));
            }
            return req;
        });

        BillingService.PurchaseIntentResult result = billingService.createIntent(user, "starter_monthly");

        assertEquals(901L, result.requestId());
        assertEquals(5, result.currentTokens());
        org.junit.jupiter.api.Assertions.assertTrue(result.checkoutUrl().contains("providerReference=cc_27_"));
    }

    @Test
    void createIntent_rejectsWhenProviderSecretsMissing() {
        appProperties.getPayment().setProviderApiKey("");
        appProperties.getPayment().setProviderSecretKey("");
        appProperties.getPayment().setWebhookSecret("replace_webhook_secret");

        UserAccount user = new UserAccount();
        ReflectionTestUtils.setField(user, "id", 33L);
        user.setTokenBalance(2);

        ResponseStatusException ex = assertThrows(
            ResponseStatusException.class,
            () -> billingService.createIntent(user, "starter_monthly")
        );

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatusCode());
    }

    @Test
    void handleWebhook_duplicateEventId_isIdempotentAndDoesNotDoubleCredit() throws Exception {
        UserAccount user = new UserAccount();
        ReflectionTestUtils.setField(user, "id", 7L);
        user.setEmail("user@test.local");
        user.setFullName("Test User");

        PurchaseRequest req = new PurchaseRequest();
        req.setUser(user);
        req.setPackCode("starter_monthly");
        req.setStatus(PurchaseStatus.PENDING);
        req.setAmountTry(new BigDecimal("149.00"));
        req.setTokenAmount(120);
        req.setProviderReference("pr_123");

        when(purchaseRequestRepository.findByProviderReference("pr_123")).thenReturn(Optional.of(req));
        when(purchaseRequestRepository.transitionStatusIfCurrent(any(), eq(PurchaseStatus.PENDING), eq(PurchaseStatus.PAID)))
            .thenReturn(1);

        AtomicInteger saves = new AtomicInteger(0);
        when(webhookEventLogRepository.save(any())).thenAnswer(invocation -> {
            if (saves.incrementAndGet() == 1) {
                return invocation.getArgument(0);
            }
            throw new DataIntegrityViolationException("duplicate webhook event");
        });

        String payload = "{\"eventId\":\"evt_001\",\"providerReference\":\"pr_123\",\"status\":\"paid\",\"tokenAmount\":120,\"amountTry\":\"149.00\",\"currency\":\"TRY\"}";
        long ts1 = Instant.now().getEpochSecond();
        String sig1 = "v1=" + sign(ts1 + "." + payload, appProperties.getPayment().getWebhookSecret());
        billingService.handleWebhook(payload, sig1, String.valueOf(ts1));

        long ts2 = ts1 + 1;
        String sig2 = "v1=" + sign(ts2 + "." + payload, appProperties.getPayment().getWebhookSecret());
        billingService.handleWebhook(payload, sig2, String.valueOf(ts2));

        verify(userService, times(1)).addTokens(eq(user), eq(120));
        assertEquals(PurchaseStatus.PAID, req.getStatus());
    }

    @Test
    void handleWebhook_tokenAmountMismatch_rejectsRequest() throws Exception {
        UserAccount user = new UserAccount();
        ReflectionTestUtils.setField(user, "id", 8L);
        user.setEmail("user@test.local");
        user.setFullName("Test User");

        PurchaseRequest req = new PurchaseRequest();
        req.setUser(user);
        req.setPackCode("starter_monthly");
        req.setStatus(PurchaseStatus.PENDING);
        req.setAmountTry(new BigDecimal("149.00"));
        req.setTokenAmount(120);
        req.setProviderReference("pr_456");

        when(purchaseRequestRepository.findByProviderReference("pr_456")).thenReturn(Optional.of(req));
        when(webhookEventLogRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        String payload = "{\"eventId\":\"evt_002\",\"providerReference\":\"pr_456\",\"status\":\"paid\",\"tokenAmount\":999,\"amountTry\":\"149.00\",\"currency\":\"TRY\"}";
        long ts = Instant.now().getEpochSecond();
        String sig = "v1=" + sign(ts + "." + payload, appProperties.getPayment().getWebhookSecret());

        ResponseStatusException ex = assertThrows(
            ResponseStatusException.class,
            () -> billingService.handleWebhook(payload, sig, String.valueOf(ts))
        );

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        verify(userService, never()).addTokens(any(), anyInt());
    }

    @Test
    void handleWebhook_timestampOutsideTolerance_rejects() throws Exception {
        String payload = "{\"eventId\":\"evt_old\",\"providerReference\":\"pr_old\",\"status\":\"paid\"}";
        long oldTs = Instant.now().minusSeconds(3600).getEpochSecond();
        String sig = "v1=" + sign(oldTs + "." + payload, appProperties.getPayment().getWebhookSecret());

        ResponseStatusException ex = assertThrows(
            ResponseStatusException.class,
            () -> billingService.handleWebhook(payload, sig, String.valueOf(oldTs))
        );

        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatusCode());
        verify(userService, never()).addTokens(any(), anyInt());
    }

    private String sign(String payload, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] out = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder(out.length * 2);
        for (byte b : out) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
