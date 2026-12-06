package com.morningstar.events.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.morningstar.events.domain.*;
import com.morningstar.events.domain.Enums.OrderStatus;
import com.morningstar.events.domain.Enums.PaymentProvider;
import com.morningstar.events.payment.PaymentGateway;
import com.morningstar.events.repo.TicketOrderRepository;
import com.morningstar.events.repo.TicketTypeRepository;
import com.morningstar.events.web.ApiException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Règle d'or : un paiement n'est JAMAIS confirmé sur la foi du navigateur.
 * Seule une notification serveur-à-serveur (webhook) à signature valide, au bon montant,
 * peut faire passer une commande à PAID et déclencher la génération des billets.
 */
@Service
@Slf4j
public class PaymentService {
    private final Map<PaymentProvider, PaymentGateway> gateways = new EnumMap<>(PaymentProvider.class);
    private final TicketOrderRepository orders;
    private final TicketTypeRepository types;
    private final TicketService tickets;
    private final MailService mail;
    private final ObjectMapper mapper;

    public PaymentService(List<PaymentGateway> list, TicketOrderRepository orders, TicketTypeRepository types,
                          TicketService tickets, MailService mail, ObjectMapper mapper) {
        list.forEach(g -> gateways.put(g.provider(), g));
        this.orders = orders;
        this.types = types;
        this.tickets = tickets;
        this.mail = mail;
        this.mapper = mapper;
    }

    public void initiate(TicketOrder order) {
        PaymentGateway g = gateways.get(order.getPaymentProvider());
        if (g == null) throw ApiException.badRequest("Moyen de paiement indisponible");
        PaymentGateway.PaymentInit init = g.initiate(order);
        order.setPaymentUrl(init.paymentUrl());
        order.setProviderReference(init.providerReference());
    }

    /** Format attendu : {"reference":"...","providerReference":"...","status":"SUCCESS|FAILED","amount":15000}. */
    @Transactional
    public void handleWebhook(PaymentProvider provider, String rawBody, String signature) {
        PaymentGateway g = gateways.get(provider);
        if (g == null || !g.verifySignature(rawBody, signature)) {
            throw ApiException.unauthorized("Signature invalide");
        }
        JsonNode n;
        try {
            n = mapper.readTree(rawBody);
        } catch (Exception e) {
            throw ApiException.badRequest("Corps invalide");
        }
        String reference = n.path("reference").asText("");
        String status = n.path("status").asText("");
        String providerRef = n.hasNonNull("providerReference") ? n.get("providerReference").asText() : null;
        BigDecimal amount = n.hasNonNull("amount") ? n.get("amount").decimalValue() : null;

        TicketOrder order = orders.lockByReference(reference).orElseThrow(() -> ApiException.notFound("Commande inconnue"));
        if (order.getPaymentProvider() != provider) throw ApiException.badRequest("Moyen de paiement incohérent");

        if ("SUCCESS".equalsIgnoreCase(status)) {
            if (amount == null || amount.compareTo(order.getTotalAmount()) != 0) {
                log.warn("Montant incohérent pour {} : reçu={} attendu={}", reference, amount, order.getTotalAmount());
                throw ApiException.badRequest("Montant incohérent");
            }
            settle(order, providerRef);
        } else if ("FAILED".equalsIgnoreCase(status)) {
            fail(order);
        }
    }

    /** Passe la commande à PAID (idempotent) et génère les billets. L'appelant doit détenir le verrou sur la commande. */
    @Transactional
    public void settle(TicketOrder o, String providerRef) {
        if (o.getStatus() == OrderStatus.PAID) return; // webhook rejoué : rien à refaire (pas de doublon de billets)

        if (o.getStatus() == OrderStatus.EXPIRED) {
            // Paiement reçu après expiration : on tente de reprendre les places, sinon remboursement requis.
            if (!reserveStock(o)) {
                o.setStatus(OrderStatus.REFUND_REQUIRED);
                orders.save(o);
                return;
            }
        } else if (o.getStatus() != OrderStatus.PENDING && o.getStatus() != OrderStatus.AWAITING_CONFIRMATION) {
            return;
        }

        o.setStatus(OrderStatus.PAID);
        o.setPaidAt(Instant.now());
        if (providerRef != null) o.setProviderReference(providerRef);
        orders.save(o);

        List<Ticket> issued = tickets.issue(o);
        StringBuilder body = new StringBuilder("Merci pour votre achat !\n\nÉvénement : ")
                .append(o.getEvent().getTitle()).append("\nCommande : ").append(o.getReference())
                .append("\n\nVos billets (présentez le QR code depuis votre espace, ou donnez ce code à l'entrée) :\n");
        issued.forEach(t -> body.append(" - ").append(t.getTicketType().getName()).append(" : ").append(t.getCode()).append('\n'));
        mail.send(o.getBuyer().getEmail(), "Vos billets – " + o.getEvent().getTitle(), body.toString());
    }

    @Transactional
    public void fail(TicketOrder o) {
        if (o.getStatus() != OrderStatus.PENDING && o.getStatus() != OrderStatus.AWAITING_CONFIRMATION) return;
        o.setStatus(OrderStatus.FAILED);
        releaseStock(o);
        orders.save(o);
    }

    /** Confirmation simulée (développement uniquement, voir DevPaymentController). */
    @Transactional
    public void confirmMock(String reference, Long buyerId) {
        TicketOrder o = orders.lockByReference(reference).orElseThrow(() -> ApiException.notFound("Commande inconnue"));
        if (!o.getBuyer().getId().equals(buyerId)) throw ApiException.forbidden("Commande d'un autre utilisateur");
        if (o.getPaymentProvider() != PaymentProvider.MOCK) throw ApiException.badRequest("Cette commande n'utilise pas le paiement simulé");
        settle(o, "MOCK-" + reference);
    }

    @Transactional
    public void expireOne(Long orderId) {
        orders.lockById(orderId).ifPresent(o -> {
            if ((o.getStatus() == OrderStatus.PENDING || o.getStatus() == OrderStatus.AWAITING_CONFIRMATION) && o.getExpiresAt() != null && o.getExpiresAt().isBefore(Instant.now())) {
                o.setStatus(OrderStatus.EXPIRED);
                releaseStock(o);
                orders.save(o);
            }
        });
    }

    /** Réserve atomiquement toutes les places d'une commande ; annule tout si l'une d'elles manque. */
    public boolean reserveStock(TicketOrder o) {
        List<OrderItem> reserved = new ArrayList<>();
        for (OrderItem i : o.getItems()) {
            if (types.reserve(i.getTicketType().getId(), i.getQuantity()) == 1) {
                reserved.add(i);
            } else {
                reserved.forEach(r -> types.release(r.getTicketType().getId(), r.getQuantity()));
                return false;
            }
        }
        return true;
    }

    public void releaseStock(TicketOrder o) {
        o.getItems().forEach(i -> types.release(i.getTicketType().getId(), i.getQuantity()));
    }
}
