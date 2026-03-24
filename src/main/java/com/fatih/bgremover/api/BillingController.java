package com.fatih.bgremover.api;

import com.fatih.bgremover.config.CurrentUser;
import com.fatih.bgremover.service.BillingService;
import com.fatih.bgremover.service.RuntimeSettingsService;
import com.fatih.bgremover.service.UserService;
import jakarta.validation.constraints.NotBlank;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/billing")
@Validated
public class BillingController {
    public record PurchaseIntentRequest(@NotBlank String packCode) {}
    public record PurchaseIntentResponse(Long requestId, String checkoutUrl, int tokenBalance, String note) {}
    public record PlanItemResponse(
        String code,
        String labelTr,
        String labelEn,
        int tokens,
        BigDecimal amountTry,
        int durationDays,
        boolean watermarkFree,
        boolean popular
    ) {}
    public record CatalogResponse(
        int defaultUserTokens,
        int tokenCostBalanced,
        int tokenCostUltra,
        List<PlanItemResponse> plans
    ) {}
    public record WebhookResponse(String status) {}

    private final BillingService billingService;
    private final UserService userService;
    private final RuntimeSettingsService runtimeSettingsService;

    public BillingController(
        BillingService billingService,
        UserService userService,
        RuntimeSettingsService runtimeSettingsService
    ) {
        this.billingService = billingService;
        this.userService = userService;
        this.runtimeSettingsService = runtimeSettingsService;
    }

    @GetMapping("/catalog")
    public CatalogResponse catalog() {
        List<PlanItemResponse> plans = billingService.catalog().stream()
            .map(plan -> new PlanItemResponse(
                plan.code(),
                plan.labelTr(),
                plan.labelEn(),
                plan.tokens(),
                plan.amountTry(),
                plan.durationDays(),
                plan.watermarkFree(),
                plan.popular()
            ))
            .toList();
        return new CatalogResponse(
            runtimeSettingsService.intValue(RuntimeSettingsService.KEY_DEFAULT_USER_TOKENS),
            runtimeSettingsService.intValue(RuntimeSettingsService.KEY_TOKEN_COST_BALANCED),
            runtimeSettingsService.intValue(RuntimeSettingsService.KEY_TOKEN_COST_ULTRA),
            plans
        );
    }

    @PostMapping("/purchase-intent")
    public PurchaseIntentResponse purchaseIntent(Authentication authentication, @RequestBody PurchaseIntentRequest request) {
        CurrentUser principal = userService.currentPrincipal(authentication);
        var user = userService.requireUser(principal.getUserId());
        BillingService.PurchaseIntentResult result = billingService.createIntent(user, request.packCode());
        return new PurchaseIntentResponse(
            result.requestId(),
            result.checkoutUrl(),
            result.currentTokens(),
            "Plan odemesi onaylandiginda tokenlar yuklenir. Sirket kurulumu yoksa resmi e-fatura degil bilgilendirme dekontu gonderilir."
        );
    }

    @PostMapping("/webhook")
    public WebhookResponse webhook(
        @RequestHeader(value = "X-Signature", required = false) String signature,
        @RequestHeader(value = "X-Signature-Timestamp", required = false) String timestamp,
        @RequestBody String payload
    ) {
        billingService.handleWebhook(payload, signature, timestamp);
        return new WebhookResponse("ok");
    }
}
