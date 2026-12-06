package com.morningstar.events.payment;

import com.morningstar.events.config.AppProperties;
import com.morningstar.events.domain.Enums.PaymentProvider;
import com.morningstar.events.domain.TicketOrder;
import com.morningstar.events.web.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Adaptateurs de paiement.
 *
 * ATTENTION : l'appel réel aux API Wave / Orange Money / carte (création de la session de paiement,
 * lecture du statut) nécessite vos identifiants marchands et la documentation du prestataire choisi :
 * il reste à brancher dans initiate() (voir TODO). La vérification de signature des webhooks (HMAC-SHA256)
 * et toute la logique de confirmation côté serveur sont, elles, déjà en place.
 * Pensez aussi à adapter le format du corps du webhook de chaque prestataire dans PaymentService.handleWebhook.
 */
abstract class HmacGateway implements PaymentGateway {
    private final PaymentProvider provider;
    private final String secret;

    HmacGateway(PaymentProvider provider, String secret) {
        this.provider = provider;
        this.secret = secret;
    }

    @Override
    public PaymentProvider provider() {
        return provider;
    }

    @Override
    public PaymentInit initiate(TicketOrder order) {
        if (secret == null || secret.isBlank()) {
            throw new ApiException(HttpStatus.NOT_IMPLEMENTED, "Passerelle " + provider + " non configurée");
        }
        // TODO : appeler l'API du prestataire (checkout / web payment), passer order.getReference() comme
        //        référence client et order.getTotalAmount() en XOF, puis retourner l'URL de paiement obtenue.
        return new PaymentInit(null, order.getReference());
    }

    @Override
    public boolean verifySignature(String rawBody, String signature) {
        if (secret == null || secret.isBlank() || signature == null || rawBody == null) return false;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String expected = HexFormat.of().formatHex(mac.doFinal(rawBody.getBytes(StandardCharsets.UTF_8)));
            return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                    signature.trim().toLowerCase().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return false;
        }
    }
}

@Component
class WaveGateway extends HmacGateway {
    WaveGateway(AppProperties p) { super(PaymentProvider.WAVE, p.payment().waveSecret()); }
}

@Component
class OrangeMoneyGateway extends HmacGateway {
    OrangeMoneyGateway(AppProperties p) { super(PaymentProvider.ORANGE_MONEY, p.payment().orangeSecret()); }
}

@Component
class CardGateway extends HmacGateway {
    CardGateway(AppProperties p) { super(PaymentProvider.CARD, p.payment().cardSecret()); }
}

/**
 * Paiement direct : l'acheteur paie sur le lien de l'organisateur (Wave, Orange Money...), puis déclare sa
 * transaction ; l'organisateur confirme la réception avant que les billets soient générés.
 */
@Component
class DirectGateway implements PaymentGateway {
    @Override
    public PaymentProvider provider() { return PaymentProvider.DIRECT; }

    @Override
    public PaymentInit initiate(TicketOrder order) {
        return new PaymentInit(order.getEvent().getPaymentLink(), "DIRECT-" + order.getReference());
    }

    @Override
    public boolean verifySignature(String rawBody, String signature) { return false; }
}

/** Paiement simulé pour le développement et les tests (désactivé par défaut). */
@Component
@ConditionalOnProperty(name = "app.payment.mock-enabled", havingValue = "true")
class MockGateway implements PaymentGateway {
    @Override
    public PaymentProvider provider() { return PaymentProvider.MOCK; }

    @Override
    public PaymentInit initiate(TicketOrder order) { return new PaymentInit(null, "MOCK-" + order.getReference()); }

    @Override
    public boolean verifySignature(String rawBody, String signature) { return false; }
}
