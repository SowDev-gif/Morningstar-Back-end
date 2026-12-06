package com.morningstar.events.web;

import com.morningstar.events.domain.Enums.OrderStatus;
import com.morningstar.events.domain.User;
import com.morningstar.events.service.OrderService;
import com.morningstar.events.dto.Dtos.*;
import com.morningstar.events.service.EventService;
import com.morningstar.events.service.StatsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/organizer")
@RequiredArgsConstructor
public class OrganizerController {
    private final EventService events;
    private final StatsService stats;
    private final OrderService orderService;

    // ---- Événements ----
    @PostMapping("/events")
    @ResponseStatus(HttpStatus.CREATED)
    public EventDto create(@AuthenticationPrincipal User u, @Valid @RequestBody EventRequest r) {
        return events.create(u, r);
    }

    @GetMapping("/events")
    public PageDto<EventDto> mine(@AuthenticationPrincipal User u, @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "20") int size) {
        return events.mine(u, page, size).toDto();
    }

    @GetMapping("/events/{id}")
    public EventDto get(@AuthenticationPrincipal User u, @PathVariable Long id) {
        return events.getMine(u, id);
    }

    @PutMapping("/events/{id}")
    public EventDto update(@AuthenticationPrincipal User u, @PathVariable Long id, @Valid @RequestBody EventRequest r) {
        return events.update(u, id, r);
    }

    @DeleteMapping("/events/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal User u, @PathVariable Long id) {
        events.delete(u, id);
    }

    @PostMapping("/events/{id}/publish")
    public EventDto publish(@AuthenticationPrincipal User u, @PathVariable Long id) {
        return events.setPublished(u, id, true);
    }

    @PostMapping("/events/{id}/unpublish")
    public EventDto unpublish(@AuthenticationPrincipal User u, @PathVariable Long id) {
        return events.setPublished(u, id, false);
    }

    // ---- Catégories de billets ----
    @PostMapping("/events/{id}/ticket-types")
    @ResponseStatus(HttpStatus.CREATED)
    public TicketTypeDto addType(@AuthenticationPrincipal User u, @PathVariable Long id, @Valid @RequestBody TicketTypeRequest r) {
        return events.addTicketType(u, id, r);
    }

    @PutMapping("/ticket-types/{typeId}")
    public TicketTypeDto updateType(@AuthenticationPrincipal User u, @PathVariable Long typeId, @Valid @RequestBody TicketTypeRequest r) {
        return events.updateTicketType(u, typeId, r);
    }

    @DeleteMapping("/ticket-types/{typeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteType(@AuthenticationPrincipal User u, @PathVariable Long typeId) {
        events.deleteTicketType(u, typeId);
    }

    // ---- Tableau de bord, ventes, participants, entrées ----
    @GetMapping("/dashboard")
    public EventStats dashboard(@AuthenticationPrincipal User u) {
        return stats.dashboard(u);
    }

    @GetMapping("/events/{id}/stats")
    public EventStats eventStats(@AuthenticationPrincipal User u, @PathVariable Long id) {
        return stats.eventStats(u, id);
    }

    @GetMapping("/events/{id}/orders")
    public PageDto<OrderDto> orders(@AuthenticationPrincipal User u, @PathVariable Long id,
                                    @RequestParam(required = false) OrderStatus status,
                                    @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return stats.orders(u, id, status, page, size);
    }

    // ---- Vérification des paiements directs ----
    @GetMapping("/pending-payments")
    public PageDto<OrderDto> pendingPayments(@AuthenticationPrincipal User u, @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "20") int size) {
        return orderService.pendingVerification(u, page, size);
    }

    @PostMapping("/orders/{orderId}/confirm-payment")
    public OrderDto confirmPayment(@AuthenticationPrincipal User u, @PathVariable Long orderId) {
        return orderService.confirmPayment(u, orderId);
    }

    @PostMapping("/orders/{orderId}/reject-payment")
    public OrderDto rejectPayment(@AuthenticationPrincipal User u, @PathVariable Long orderId,
                                  @Valid @RequestBody RejectRequest r) {
        return orderService.rejectPayment(u, orderId, r.reason());
    }

    @GetMapping("/events/{id}/attendees")
    public PageDto<AttendeeDto> attendees(@AuthenticationPrincipal User u, @PathVariable Long id,
                                          @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return stats.attendees(u, id, page, size);
    }

    @GetMapping("/events/{id}/scans")
    public PageDto<ScanLogDto> scans(@AuthenticationPrincipal User u, @PathVariable Long id,
                                     @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return stats.scans(u, id, page, size);
    }
}
