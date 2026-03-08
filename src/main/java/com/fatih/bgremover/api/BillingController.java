package com.fatih.bgremover.api;

import com.fatih.bgremover.config.CurrentUser;
import com.fatih.bgremover.service.BillingService;
import com.fatih.bgremover.service.UserService;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/billing")
@Validated
public class BillingController {
    public record PurchaseIntentRequest(@NotBlank String packCode) {}
    public record PurchaseIntentResponse(Long requestId, String checkoutUrl, int tokenBalance, String note) {}
    public record WebhookResponse(String status) {}

    private final BillingService billingService;
    private final UserService userService;

    public BillingController(BillingService billingService, UserService userService) {
        this.billingService = billingService;
        this.userService = userService;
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
            "Turkiye'de resmi fatura icin sirket kurulumu gerekir. Bu surumde odeme dekontu maili gonderilir."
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
