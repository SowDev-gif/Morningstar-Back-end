package com.morningstar.events.dto;

import com.morningstar.events.domain.*;
import com.morningstar.events.dto.Dtos.*;
import java.math.BigDecimal;
import java.util.Comparator;

public final class Mapper {
    private Mapper() {}

    public static UserDto user(User u) {
        return new UserDto(u.getId(), u.getEmail(), u.getFullName(), u.getPictureUrl(), u.getRole(),
                u.getOrganizationName(), u.isEnabled());
    }

    public static TicketTypeDto ticketType(TicketType t) {
        return new TicketTypeDto(t.getId(), t.getName(), t.getKind(), t.getPrice(), t.getQuantity(), t.getSold(),
                Math.max(0, t.getQuantity() - t.getSold()), t.getSaleStart(), t.getSaleEnd(), t.isSalesEnabled(),
                t.getDesignJson());
    }

    /** Vue publique : le lien de paiement n'est exposé qu'à l'acheteur d'une commande (voir order()). */
    public static EventDto event(Event e) {
        return build(e, false);
    }

    /** Vue organisateur / admin : inclut le lien et les consignes de paiement. */
    public static EventDto eventFull(Event e) {
        return build(e, true);
    }

    private static EventDto build(Event e, boolean full) {
        User o = e.getOrganizer();
        String orgName = o.getOrganizationName() != null ? o.getOrganizationName() : o.getFullName();
        BigDecimal min = e.getTicketTypes().stream().filter(TicketType::isSalesEnabled)
                .map(TicketType::getPrice).min(Comparator.naturalOrder()).orElse(null);
        return new EventDto(e.getId(), e.getTitle(), e.getDescription(), e.getCategory(), e.getCity(), e.getVenue(),
                e.getStartAt(), e.getEndAt(), e.getPosterUrl(), e.getCapacity(), e.getStatus(),
                e.getRejectionReason(), e.isPublished(), new OrganizerDto(o.getId(), orgName), min,
                e.getTicketTypes().stream().map(Mapper::ticketType).toList(),
                full ? e.getPaymentLink() : null, full ? e.getPaymentInstructions() : null);
    }

    public static OrderDto order(TicketOrder o) {
        return new OrderDto(o.getId(), o.getReference(), o.getStatus(), o.getEvent().getId(),
                o.getEvent().getTitle(), o.getBuyer().getFullName(), o.getBuyer().getEmail(), o.getTotalAmount(),
                o.getCommissionAmount(), o.getPaymentProvider(), o.getPaymentUrl(), o.getCreatedAt(), o.getPaidAt(),
                o.getExpiresAt(),
                o.getItems().stream().map(i -> new OrderItemDto(i.getTicketType().getName(),
                        i.getTicketType().getKind(), i.getQuantity(), i.getUnitPrice())).toList(),
                o.getEvent().getPaymentInstructions(), o.getPaymentReference(), o.getPayerPhone(),
                o.getRejectionReason(), o.getDeclaredAt());
    }

    public static ReportDto report(Report r) {
        return new ReportDto(r.getId(), r.getEvent().getId(), r.getEvent().getTitle(), r.getReporter().getEmail(),
                r.getReason(), r.getStatus(), r.getCreatedAt());
    }
}
