package com.morningstar.events.service;

import com.morningstar.events.config.AppProperties;
import com.morningstar.events.domain.*;
import com.morningstar.events.domain.Enums.*;
import com.morningstar.events.dto.Dtos.*;
import com.morningstar.events.dto.Mapper;
import com.morningstar.events.repo.TicketOrderRepository;
import com.morningstar.events.repo.TicketTypeRepository;
import com.morningstar.events.web.ApiException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OrderService {
    private static final int MAX_TICKETS_PER_ORDER = 10;
    private static final String REF_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final SecureRandom RNG = new SecureRandom();

    private final TicketTypeRepository types;
    private final TicketOrderRepository orders;
    private final PaymentService payments;
    private final AppProperties props;
    private final MailService mail;

    /**
     * Crée une commande : les places sont réservées de façon atomique (pas de survente) pendant
     * {@code app.order-ttl-minutes}. L'en-tête Idempotency-Key empêche les doubles commandes (double clic, retry réseau).
     */
    @Transactional
    public OrderDto create(User buyer, OrderRequest req, String idempotencyKey) {
        String key = (idempotencyKey == null || idempotencyKey.isBlank()) ? null : idempotencyKey.trim();
        if (key != null) {
            Optional<TicketOrder> existing = orders.findByBuyerIdAndIdempotencyKey(buyer.getId(), key);
            if (existing.isPresent()) return Mapper.order(existing.get());
        }

        Map<Long, Integer> qty = new LinkedHashMap<>();
        req.items().forEach(i -> qty.merge(i.ticketTypeId(), i.quantity(), Integer::sum));
        int totalQty = qty.values().stream().mapToInt(Integer::intValue).sum();
        if (totalQty > MAX_TICKETS_PER_ORDER) throw ApiException.badRequest("Maximum " + MAX_TICKETS_PER_ORDER + " billets par commande");

        List<TicketType> list = types.findAllById(qty.keySet());
        if (list.size() != qty.size()) throw ApiException.notFound("Type de billet introuvable");
        Event event = list.get(0).getEvent();
        if (list.stream().anyMatch(t -> !t.getEvent().getId().equals(event.getId()))) {
            throw ApiException.badRequest("Une commande ne peut concerner qu'un seul événement");
        }

        Instant now = Instant.now();
        Instant end = event.getEndAt() != null ? event.getEndAt() : event.getStartAt();
        if (event.getStatus() != EventStatus.APPROVED || !event.isPublished() || end.isBefore(now)) {
            throw ApiException.conflict("Cet événement n'est pas ouvert à la vente");
        }

        TicketOrder o = new TicketOrder();
        o.setReference("MS-" + randomRef(8));
        o.setBuyer(buyer);
        o.setEvent(event);
        o.setPaymentProvider(req.provider());
        o.setIdempotencyKey(key);
        o.setExpiresAt(now.plus(props.orderTtlMinutes(), ChronoUnit.MINUTES));

        BigDecimal total = BigDecimal.ZERO;
        for (TicketType t : list) {
            int q = qty.get(t.getId());
            if (!t.isSalesEnabled()) throw ApiException.conflict("Les ventes sont fermées pour « " + t.getName() + " »");
            if (t.getSaleStart() != null && now.isBefore(t.getSaleStart())) throw ApiException.conflict("Les ventes de « " + t.getName() + " » n'ont pas commencé");
            if (t.getSaleEnd() != null && now.isAfter(t.getSaleEnd())) throw ApiException.conflict("Les ventes de « " + t.getName() + " » sont terminées");
            if (types.reserve(t.getId(), q) == 0) throw ApiException.conflict("Plus assez de places pour « " + t.getName() + " »");

            OrderItem item = new OrderItem();
            item.setPurchase(o);
            item.setTicketType(t);
            item.setQuantity(q);
            item.setUnitPrice(t.getPrice());
            o.getItems().add(item);
            total = total.add(t.getPrice().multiply(BigDecimal.valueOf(q)));
        }

        boolean free = total.signum() == 0;
        if (free) o.setPaymentProvider(PaymentProvider.FREE);
        else if (req.provider() == PaymentProvider.FREE) throw ApiException.badRequest("Moyen de paiement invalide pour une commande payante");
        else if (req.provider() == PaymentProvider.MOCK && !props.payment().mockEnabled()) throw ApiException.badRequest("Paiement simulé désactivé");
        else if (req.provider() == PaymentProvider.DIRECT
                && (event.getPaymentLink() == null || event.getPaymentLink().isBlank())) {
            throw ApiException.conflict("L'organisateur n'a pas encore renseigné son lien de paiement");
        }

        BigDecimal pct = event.getCommissionPercent() != null ? event.getCommissionPercent() : props.commissionPercent();
        BigDecimal commission = total.multiply(pct).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        o.setTotalAmount(total);
        o.setCommissionAmount(commission);
        o.setOrganizerAmount(total.subtract(commission));

        o = orders.save(o);
        if (free) payments.settle(o, "FREE");
        else payments.initiate(o);
        return Mapper.order(o);
    }

    @Transactional(readOnly = true)
    public PageDto<OrderDto> mine(User buyer, int page, int size) {
        return PageDto.of(orders.findByBuyerId(buyer.getId(),
                PageRequest.of(page, EventService.clamp(size), Sort.by(Sort.Direction.DESC, "createdAt"))).map(Mapper::order));
    }

    @Transactional(readOnly = true)
    public OrderDto get(User user, String reference) {
        TicketOrder o = orders.findByReference(reference).orElseThrow(() -> ApiException.notFound("Commande introuvable"));
        if (!o.getBuyer().getId().equals(user.getId()) && user.getRole() != Role.ADMIN) throw ApiException.forbidden("Accès refusé");
        return Mapper.order(o);
    }

    // ---------- Paiement direct vers l'organisateur ----------

    /** L'acheteur a payé sur le lien de l'organisateur : il déclare la référence de transaction. */
    @Transactional
    public OrderDto declarePayment(User buyer, String reference, DeclarePaymentRequest req) {
        TicketOrder o = orders.lockByReference(reference).orElseThrow(() -> ApiException.notFound("Commande introuvable"));
        if (!o.getBuyer().getId().equals(buyer.getId())) throw ApiException.forbidden("Commande d'un autre utilisateur");
        if (o.getPaymentProvider() != PaymentProvider.DIRECT) throw ApiException.badRequest("Cette commande n'utilise pas le paiement direct");
        if (o.getStatus() == OrderStatus.AWAITING_CONFIRMATION) return Mapper.order(o); // déjà déclarée
        if (o.getStatus() != OrderStatus.PENDING && o.getStatus() != OrderStatus.EXPIRED) {
            throw ApiException.conflict("Cette commande ne peut plus recevoir de déclaration de paiement");
        }
        String ref = req.transactionRef().trim().toUpperCase();
        boolean alreadyUsed = orders.existsByEventIdAndPaymentReferenceAndStatusIn(o.getEvent().getId(), ref,
                List.of(OrderStatus.AWAITING_CONFIRMATION, OrderStatus.PAID));
        if (alreadyUsed) throw ApiException.conflict("Cette référence de transaction a déjà été utilisée");
        if (o.getStatus() == OrderStatus.EXPIRED && !payments.reserveStock(o)) {
            throw ApiException.conflict("Les places ne sont plus disponibles. Contactez l'organisateur pour un remboursement.");
        }
        o.setPaymentReference(ref);
        o.setPayerPhone(req.payerPhone() == null || req.payerPhone().isBlank() ? null : req.payerPhone().trim());
        o.setDeclaredAt(Instant.now());
        o.setRejectionReason(null);
        o.setStatus(OrderStatus.AWAITING_CONFIRMATION);
        o.setExpiresAt(Instant.now().plus(props.verificationTtlHours(), ChronoUnit.HOURS));
        orders.save(o);
        mail.send(o.getEvent().getOrganizer().getEmail(), "Paiement à vérifier : " + o.getEvent().getTitle(),
                "Un acheteur déclare avoir payé " + o.getTotalAmount() + " FCFA (commande " + o.getReference()
                        + ", référence de transaction " + ref + ").\n\nVérifiez la réception sur votre compte, puis confirmez ou refusez le paiement dans votre espace organisateur.");
        return Mapper.order(o);
    }

    /** Paiements déclarés en attente de vérification (organisateur : ses événements ; admin : tous). */
    @Transactional(readOnly = true)
    public PageDto<OrderDto> pendingVerification(User actor, int page, int size) {
        org.springframework.data.domain.Pageable p = PageRequest.of(page, EventService.clamp(size), Sort.by("declaredAt").ascending());
        org.springframework.data.domain.Page<TicketOrder> r = actor.getRole() == Role.ADMIN
                ? orders.findByStatus(OrderStatus.AWAITING_CONFIRMATION, p)
                : orders.findByEventOrganizerIdAndStatus(actor.getId(), OrderStatus.AWAITING_CONFIRMATION, p);
        return PageDto.of(r.map(Mapper::order));
    }

    /** L'organisateur confirme avoir reçu l'argent : c'est SEULEMENT à ce moment que les billets sont générés. */
    @Transactional
    public OrderDto confirmPayment(User actor, Long orderId) {
        TicketOrder o = lockManaged(actor, orderId);
        if (o.getBuyer().getId().equals(actor.getId())) {
            throw ApiException.forbidden("Vous ne pouvez pas confirmer votre propre achat");
        }
        boolean confirmable = o.getStatus() == OrderStatus.AWAITING_CONFIRMATION
                || (o.getStatus() == OrderStatus.EXPIRED && o.getPaymentReference() != null);
        if (!confirmable) throw ApiException.conflict("Aucun paiement déclaré à confirmer pour cette commande");
        payments.settle(o, o.getPaymentReference());
        return Mapper.order(o); // PAID, ou REFUND_REQUIRED si les places ont été reprises entre-temps
    }

    @Transactional
    public OrderDto rejectPayment(User actor, Long orderId, String reason) {
        TicketOrder o = lockManaged(actor, orderId);
        if (o.getStatus() != OrderStatus.AWAITING_CONFIRMATION) throw ApiException.conflict("Aucun paiement en attente pour cette commande");
        o.setStatus(OrderStatus.FAILED);
        o.setRejectionReason(reason.trim());
        payments.releaseStock(o);
        orders.save(o);
        mail.send(o.getBuyer().getEmail(), "Paiement non confirmé : " + o.getEvent().getTitle(),
                "L'organisateur n'a pas pu confirmer votre paiement (commande " + o.getReference() + ").\nMotif : "
                        + reason.trim() + "\n\nVous pouvez repasser une commande.");
        return Mapper.order(o);
    }

    private TicketOrder lockManaged(User actor, Long orderId) {
        TicketOrder o = orders.lockById(orderId).orElseThrow(() -> ApiException.notFound("Commande introuvable"));
        if (actor.getRole() != Role.ADMIN && !o.getEvent().getOrganizer().getId().equals(actor.getId())) {
            throw ApiException.forbidden("Cette commande ne concerne pas vos événements");
        }
        return o;
    }

    private static String randomRef(int len) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < len; i++) sb.append(REF_ALPHABET.charAt(RNG.nextInt(REF_ALPHABET.length())));
        return sb.toString();
    }
}
