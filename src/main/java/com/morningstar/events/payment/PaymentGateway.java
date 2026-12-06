package com.morningstar.events.payment;

import com.morningstar.events.domain.Enums.PaymentProvider;
import com.morningstar.events.domain.TicketOrder;

public interface PaymentGateway {
    PaymentProvider provider();

    /** Démarre le paiement chez le prestataire et retourne l'URL de paiement à ouvrir côté client (si applicable). */
    PaymentInit initiate(TicketOrder order);

    /** Vérifie la signature de la notification serveur-à-serveur. */
    boolean verifySignature(String rawBody, String signature);

    record PaymentInit(String paymentUrl, String providerReference) {}
}
