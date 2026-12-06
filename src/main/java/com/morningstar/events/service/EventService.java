package com.morningstar.events.service;

import com.morningstar.events.config.AppProperties;
import com.morningstar.events.domain.*;
import com.morningstar.events.domain.Enums.*;
import com.morningstar.events.dto.Dtos.*;
import com.morningstar.events.dto.Mapper;
import com.morningstar.events.repo.*;
import com.morningstar.events.web.ApiException;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EventService {
    private final EventRepository events;
    private final TicketTypeRepository ticketTypes;
    private final TicketOrderRepository orders;
    private final ReportRepository reports;
    private final UserRepository users;
    private final MailService mail;
    private final AppProperties props;

    // ======================= Organisateur : événements =======================

    @Transactional
    public EventDto create(User organizer, EventRequest r) {
        validateDates(r);
        Event e = new Event();
        e.setOrganizer(organizer);
        apply(e, r);
        e.setStatus(EventStatus.PENDING); // doit être validé par un super utilisateur
        e = events.save(e);
        if (props.adminEmails() != null) {
            for (String admin : props.adminEmails()) {
                if (!admin.isBlank()) {
                    mail.send(admin.trim(), "Nouvel événement à valider : " + e.getTitle(),
                            "L'organisateur " + organizer.getEmail() + " a soumis l'événement « " + e.getTitle()
                                    + " » (id " + e.getId() + ").");
                }
            }
        }
        return Mapper.eventFull(e);
    }

    @Transactional
    public EventDto update(User user, Long id, EventRequest r) {
        Event e = requireOwned(user, id);
        if (e.getStatus() == EventStatus.CANCELLED) throw ApiException.conflict("Événement annulé");
        validateDates(r);
        boolean hasPaid = e.getTicketTypes().stream().anyMatch(t -> t.getPrice().signum() > 0);
        if (hasPaid && blankToNull(r.paymentLink()) == null) {
            throw ApiException.badRequest("Le lien de paiement est obligatoire tant que des billets payants existent");
        }
        apply(e, r);
        // Toute modification d'un événement approuvé ou refusé repasse en validation.
        if (e.getStatus() == EventStatus.APPROVED || e.getStatus() == EventStatus.REJECTED) {
            e.setStatus(EventStatus.PENDING);
            e.setRejectionReason(null);
        }
        return Mapper.eventFull(events.save(e));
    }

    @Transactional
    public void delete(User user, Long id) {
        Event e = requireOwned(user, id);
        if (orders.existsByEventId(id)) { // des commandes existent : on annule au lieu de supprimer
            e.setStatus(EventStatus.CANCELLED);
            e.setPublished(false);
            events.save(e);
        } else {
            reports.deleteByEventId(id);
            events.delete(e);
        }
    }

    @Transactional
    public EventDto setPublished(User user, Long id, boolean published) {
        Event e = requireOwned(user, id);
        e.setPublished(published);
        return Mapper.eventFull(events.save(e));
    }

    public PageDtoHolder mine(User user, int page, int size) {
        return new PageDtoHolder(events.findByOrganizerId(user.getId(),
                PageRequest.of(page, clamp(size), Sort.by(Sort.Direction.DESC, "createdAt"))).map(Mapper::eventFull));
    }

    public EventDto getMine(User user, Long id) {
        return Mapper.eventFull(requireOwned(user, id));
    }

    // ======================= Organisateur : types de billets =======================

    @Transactional
    public TicketTypeDto addTicketType(User user, Long eventId, TicketTypeRequest r) {
        Event e = requireOwned(user, eventId);
        if (e.getStatus() == EventStatus.CANCELLED) throw ApiException.conflict("Événement annulé");
        validateSale(r);
        requirePaymentLinkIfPaid(e, r);
        checkCapacity(e, r.quantity(), null);
        TicketType t = new TicketType();
        t.setEvent(e);
        applyType(t, r);
        t = ticketTypes.save(t);
        e.getTicketTypes().add(t);
        return Mapper.ticketType(t);
    }

    @Transactional
    public TicketTypeDto updateTicketType(User user, Long typeId, TicketTypeRequest r) {
        TicketType t = ticketTypes.findById(typeId).orElseThrow(() -> ApiException.notFound("Type de billet introuvable"));
        Event e = requireOwned(user, t.getEvent().getId());
        validateSale(r);
        requirePaymentLinkIfPaid(e, r);
        if (r.quantity() < t.getSold()) throw ApiException.badRequest("La quantité ne peut pas être inférieure aux billets déjà vendus (" + t.getSold() + ")");
        checkCapacity(e, r.quantity(), t.getId());
        applyType(t, r);
        return Mapper.ticketType(ticketTypes.save(t));
    }

    @Transactional
    public void deleteTicketType(User user, Long typeId) {
        TicketType t = ticketTypes.findById(typeId).orElseThrow(() -> ApiException.notFound("Type de billet introuvable"));
        Event e = requireOwned(user, t.getEvent().getId());
        if (t.getSold() > 0) throw ApiException.conflict("Des billets ont déjà été vendus : désactivez plutôt les ventes");
        e.getTicketTypes().remove(t);
    }

    // ======================= Public =======================

    public PageDtoHolder search(Category category, String city, String q, Instant from, Instant to,
                                BigDecimal maxPrice, int page, int size) {
        Instant now = Instant.now();
        Instant lower = (from == null || from.isBefore(now)) ? now : from;
        Specification<Event> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("status"), EventStatus.APPROVED));
            p.add(cb.isTrue(root.get("published")));
            p.add(cb.greaterThanOrEqualTo(root.<Instant>get("startAt"), lower));
            if (to != null) p.add(cb.lessThanOrEqualTo(root.<Instant>get("startAt"), to));
            if (category != null) p.add(cb.equal(root.get("category"), category));
            if (city != null && !city.isBlank()) p.add(cb.equal(cb.lower(root.<String>get("city")), city.trim().toLowerCase()));
            if (q != null && !q.isBlank()) {
                String like = "%" + q.trim().toLowerCase() + "%";
                p.add(cb.or(cb.like(cb.lower(root.<String>get("title")), like),
                        cb.like(cb.lower(root.<String>get("description")), like)));
            }
            if (maxPrice != null) {
                Subquery<Long> sq = query.subquery(Long.class);
                Root<TicketType> t = sq.from(TicketType.class);
                sq.select(t.<Long>get("id")).where(cb.equal(t.get("event"), root),
                        cb.lessThanOrEqualTo(t.<BigDecimal>get("price"), maxPrice));
                p.add(cb.exists(sq));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };
        Pageable pageable = PageRequest.of(page, clamp(size), Sort.by("startAt").ascending());
        return new PageDtoHolder(events.findAll(spec, pageable).map(Mapper::event));
    }

    public EventDto getPublic(Long id, User viewer) {
        Event e = events.findById(id).orElseThrow(() -> ApiException.notFound("Événement introuvable"));
        boolean visible = e.getStatus() == EventStatus.APPROVED && e.isPublished();
        boolean privileged = viewer != null
                && (viewer.getRole() == Role.ADMIN || e.getOrganizer().getId().equals(viewer.getId()));
        if (!visible && !privileged) throw ApiException.notFound("Événement introuvable");
        return privileged ? Mapper.eventFull(e) : Mapper.event(e);
    }

    public List<EventDto> popular(int size) {
        List<Long> ids = events.findPopularIds(EventStatus.APPROVED, Instant.now(), PageRequest.of(0, Math.min(Math.max(size, 1), 20)));
        Map<Long, Event> byId = events.findAllById(ids).stream().collect(Collectors.toMap(Event::getId, Function.identity()));
        return ids.stream().map(byId::get).filter(Objects::nonNull).map(Mapper::event).toList();
    }

    public List<EventDto> recommended(User viewer, int size) {
        if (viewer != null) {
            List<Category> cats = orders.findPurchasedCategories(viewer.getId(), OrderStatus.PAID);
            if (!cats.isEmpty()) {
                List<EventDto> list = events.findUpcomingByCategories(EventStatus.APPROVED, Instant.now(), cats,
                        PageRequest.of(0, Math.min(Math.max(size, 1), 20))).stream().map(Mapper::event).toList();
                if (!list.isEmpty()) return list;
            }
        }
        return popular(size);
    }

    public List<OrganizerDto> popularOrganizers(int size) {
        List<Long> ids = events.findPopularOrganizerIds(EventStatus.APPROVED, PageRequest.of(0, Math.min(Math.max(size, 1), 20)));
        Map<Long, User> byId = users.findAllById(ids).stream().collect(Collectors.toMap(User::getId, Function.identity()));
        return ids.stream().map(byId::get).filter(Objects::nonNull)
                .map(u -> new OrganizerDto(u.getId(), u.getOrganizationName() != null ? u.getOrganizationName() : u.getFullName()))
                .toList();
    }

    @Transactional
    public void report(User reporter, Long eventId, String reason) {
        Event e = events.findById(eventId).orElseThrow(() -> ApiException.notFound("Événement introuvable"));
        Report r = new Report();
        r.setEvent(e);
        r.setReporter(reporter);
        r.setReason(reason.trim());
        reports.save(r);
    }

    // ======================= Utilitaires =======================

    /** Charge l'événement et vérifie que l'utilisateur en est l'organisateur (ou un administrateur). */
    public Event requireOwned(User user, Long id) {
        Event e = events.findById(id).orElseThrow(() -> ApiException.notFound("Événement introuvable"));
        if (user.getRole() != Role.ADMIN && !e.getOrganizer().getId().equals(user.getId())) {
            throw ApiException.forbidden("Cet événement ne vous appartient pas");
        }
        return e;
    }

    static int clamp(int size) {
        return Math.min(Math.max(size, 1), 50);
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    private void requirePaymentLinkIfPaid(Event e, TicketTypeRequest r) {
        if (r.price().signum() > 0 && (e.getPaymentLink() == null || e.getPaymentLink().isBlank())) {
            throw ApiException.badRequest("Ajoutez d'abord votre lien de paiement à l'événement pour vendre des billets payants");
        }
    }

    private void validateDates(EventRequest r) {
        if (r.endAt() != null && !r.endAt().isAfter(r.startAt())) {
            throw ApiException.badRequest("La date de fin doit être postérieure à la date de début");
        }
    }

    private void apply(Event e, EventRequest r) {
        e.setTitle(r.title().trim());
        e.setDescription(r.description().trim());
        e.setCategory(r.category());
        e.setCity(r.city().trim());
        e.setVenue(r.venue().trim());
        e.setStartAt(r.startAt());
        e.setEndAt(r.endAt());
        e.setPosterUrl(r.posterUrl());
        e.setPaymentLink(blankToNull(r.paymentLink()));
        e.setPaymentInstructions(blankToNull(r.paymentInstructions()));
        e.setCapacity(r.capacity());
    }

    private void validateSale(TicketTypeRequest r) {
        if (r.saleStart() != null && r.saleEnd() != null && !r.saleEnd().isAfter(r.saleStart())) {
            throw ApiException.badRequest("La fin de la période de vente doit suivre son début");
        }
    }

    private void checkCapacity(Event e, int newQty, Long excludeTypeId) {
        if (e.getCapacity() == null) return;
        int others = e.getTicketTypes().stream().filter(t -> !t.getId().equals(excludeTypeId))
                .mapToInt(TicketType::getQuantity).sum();
        if (others + newQty > e.getCapacity()) {
            throw ApiException.badRequest("Le total des billets dépasse la capacité de l'événement (" + e.getCapacity() + ")");
        }
    }

    private void applyType(TicketType t, TicketTypeRequest r) {
        t.setName(r.name().trim());
        t.setKind(r.kind());
        t.setPrice(r.price());
        t.setQuantity(r.quantity());
        t.setSaleStart(r.saleStart());
        t.setSaleEnd(r.saleEnd());
        t.setSalesEnabled(r.salesEnabled() == null || r.salesEnabled());
        t.setDesignJson(r.designJson());
    }

    /** Petit conteneur pour renvoyer des pages déjà mappées en DTO. */
    public record PageDtoHolder(org.springframework.data.domain.Page<EventDto> page) {
        public PageDto<EventDto> toDto() {
            return PageDto.of(page);
        }
    }
}
