package com.morningstar.events.service;

import com.morningstar.events.domain.*;
import com.morningstar.events.domain.Enums.*;
import com.morningstar.events.dto.Dtos.*;
import com.morningstar.events.dto.Mapper;
import com.morningstar.events.repo.*;
import com.morningstar.events.web.ApiException;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Actions réservées au(x) super utilisateur(s) ADMIN. */
@Service
@RequiredArgsConstructor
@Transactional
public class AdminService {
    private final UserRepository users;
    private final EventRepository events;
    private final TicketOrderRepository orders;
    private final TicketRepository tickets;
    private final TicketTypeRepository types;
    private final ReportRepository reports;
    private final MailService mail;

    // ---------- Utilisateurs ----------

    @Transactional(readOnly = true)
    public PageDto<UserDto> users(Role role, String q, int page, int size) {
        Pageable p = PageRequest.of(page, EventService.clamp(size), Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<User> result;
        if (q != null && !q.isBlank()) result = users.findByEmailContainingIgnoreCaseOrFullNameContainingIgnoreCase(q.trim(), q.trim(), p);
        else if (role != null) result = users.findByRole(role, p);
        else result = users.findAll(p);
        return PageDto.of(result.map(Mapper::user));
    }

    public UserDto setEnabled(User admin, Long id, boolean enabled) {
        if (admin.getId().equals(id)) throw ApiException.badRequest("Vous ne pouvez pas suspendre votre propre compte");
        User u = users.findById(id).orElseThrow(() -> ApiException.notFound("Utilisateur introuvable"));
        u.setEnabled(enabled);
        return Mapper.user(users.save(u));
    }

    public UserDto setRole(User admin, Long id, Role role) {
        if (admin.getId().equals(id)) throw ApiException.badRequest("Vous ne pouvez pas modifier votre propre rôle");
        User u = users.findById(id).orElseThrow(() -> ApiException.notFound("Utilisateur introuvable"));
        u.setRole(role);
        return Mapper.user(users.save(u));
    }

    // ---------- Validation des événements ----------

    @Transactional(readOnly = true)
    public PageDto<EventDto> events(EventStatus status, int page, int size) {
        Pageable p = PageRequest.of(page, EventService.clamp(size), Sort.by(Sort.Direction.ASC, "createdAt"));
        Page<Event> result = status != null ? events.findByStatus(status, p) : events.findAll(p);
        return PageDto.of(result.map(Mapper::eventFull));
    }

    public EventDto approve(Long id) {
        Event e = event(id);
        boolean hasPaid = e.getTicketTypes().stream().anyMatch(t -> t.getPrice().signum() > 0);
        if (hasPaid && (e.getPaymentLink() == null || e.getPaymentLink().isBlank())) {
            throw ApiException.conflict("Impossible d'approuver : l'organisateur n'a pas renseigné son lien de paiement");
        }
        e.setStatus(EventStatus.APPROVED);
        e.setRejectionReason(null);
        e.setReviewedAt(Instant.now());
        events.save(e);
        mail.send(e.getOrganizer().getEmail(), "Votre événement est approuvé : " + e.getTitle(),
                "Bonne nouvelle ! « " + e.getTitle() + " » est validé et visible sur Morningstar Events. Vous pouvez vendre vos billets.");
        return Mapper.eventFull(e);
    }

    public EventDto reject(Long id, String reason) {
        Event e = event(id);
        e.setStatus(EventStatus.REJECTED);
        e.setRejectionReason(reason.trim());
        e.setReviewedAt(Instant.now());
        events.save(e);
        mail.send(e.getOrganizer().getEmail(), "Votre événement n'a pas été validé : " + e.getTitle(),
                "Motif : " + reason.trim() + "\n\nVous pouvez modifier l'événement et le soumettre à nouveau.");
        return Mapper.eventFull(e);
    }

    public EventDto setCommission(Long id, BigDecimal percent) {
        Event e = event(id);
        e.setCommissionPercent(percent); // s'applique aux prochaines commandes
        return Mapper.eventFull(events.save(e));
    }

    private Event event(Long id) {
        return events.findById(id).orElseThrow(() -> ApiException.notFound("Événement introuvable"));
    }

    // ---------- Transactions / remboursements ----------

    @Transactional(readOnly = true)
    public PageDto<OrderDto> transactions(OrderStatus status, int page, int size) {
        Pageable p = PageRequest.of(page, EventService.clamp(size), Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<TicketOrder> result = status != null ? orders.findByStatus(status, p) : orders.findAll(p);
        return PageDto.of(result.map(Mapper::order));
    }

    /**
     * Marque la commande remboursée, annule les billets et remet les places en vente.
     * Le reversement d'argent auprès de Wave / Orange Money / banque reste à effectuer via le prestataire.
     */
    public OrderDto refund(Long orderId) {
        TicketOrder o = orders.lockById(orderId).orElseThrow(() -> ApiException.notFound("Commande introuvable"));
        if (o.getStatus() != OrderStatus.PAID && o.getStatus() != OrderStatus.REFUND_REQUIRED) {
            throw ApiException.conflict("Seules les commandes payées peuvent être remboursées");
        }
        boolean stockHeld = o.getStatus() == OrderStatus.PAID;
        o.setStatus(OrderStatus.REFUNDED);
        tickets.findByPurchaseId(o.getId()).forEach(t -> {
            t.setStatus(TicketStatus.CANCELLED);
            tickets.save(t);
        });
        if (stockHeld) o.getItems().forEach(i -> types.release(i.getTicketType().getId(), i.getQuantity()));
        orders.save(o);
        mail.send(o.getBuyer().getEmail(), "Remboursement de votre commande " + o.getReference(),
                "Votre commande a été remboursée et vos billets sont annulés.");
        return Mapper.order(o);
    }

    // ---------- Statistiques / signalements ----------

    @Transactional(readOnly = true)
    public AdminStats stats() {
        BigDecimal gross = orders.sumTotalAll(OrderStatus.PAID);
        BigDecimal commission = orders.sumCommissionAll(OrderStatus.PAID);
        return new AdminStats(users.count(), users.countByRole(Role.ORGANISATEUR),
                events.countByStatus(EventStatus.PENDING), events.countByStatus(EventStatus.APPROVED),
                events.countByStatus(EventStatus.REJECTED), tickets.countByStatusNot(TicketStatus.CANCELLED),
                gross == null ? BigDecimal.ZERO : gross, commission == null ? BigDecimal.ZERO : commission,
                reports.countByStatus(ReportStatus.OPEN));
    }

    @Transactional(readOnly = true)
    public PageDto<ReportDto> reports(ReportStatus status, int page, int size) {
        Pageable p = PageRequest.of(page, EventService.clamp(size), Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Report> result = status != null ? reports.findByStatus(status, p) : reports.findAll(p);
        return PageDto.of(result.map(Mapper::report));
    }

    public ReportDto resolveReport(Long id) {
        Report r = reports.findById(id).orElseThrow(() -> ApiException.notFound("Signalement introuvable"));
        r.setStatus(ReportStatus.RESOLVED);
        return Mapper.report(reports.save(r));
    }
}
