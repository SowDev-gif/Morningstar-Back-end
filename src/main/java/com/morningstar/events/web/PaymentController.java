package com.morningstar.events.web;

import com.morningstar.events.domain.Enums.PaymentProvider;
import com.morningstar.events.domain.User;
import com.morningstar.events.service.PaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class PaymentController {
    private final PaymentService payments;

    /** Webhook serveur-à-serveur : seule source de vérité pour confirmer un paiement. Signature HMAC dans X-Signature. */
    @PostMapping("/api/payments/webhook/{provider}")
    public ResponseEntity<Void> webhook(@PathVariable String provider,
                                        @RequestHeader(value = "X-Signature", required = false) String signature,
                                        @RequestBody String rawBody) {
        PaymentProvider p = PaymentProvider.valueOf(provider.toUpperCase().replace('-', '_'));
        payments.handleWebhook(p, rawBody, signature);
        return ResponseEntity.ok().build();
    }

    /** Développement uniquement (app.payment.mock-enabled=true) : simule un paiement réussi. */
    @RestController
    @ConditionalOnProperty(name = "app.payment.mock-enabled", havingValue = "true")
    @RequiredArgsConstructor
    public static class Dev {
        private final PaymentService payments;

        @PostMapping("/api/dev/payments/{reference}/confirm")
        public ResponseEntity<Void> confirm(@PathVariable String reference, @AuthenticationPrincipal User u) {
            payments.confirmMock(reference, u.getId());
            return ResponseEntity.ok().build();
        }
    }
}
