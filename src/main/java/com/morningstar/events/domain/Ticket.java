package com.morningstar.events.domain;

import com.morningstar.events.domain.Enums.TicketStatus;
import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "tickets", indexes = @Index(name = "idx_ticket_event", columnList = "event_id"))
@Getter @Setter @NoArgsConstructor
public class Ticket {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Code unique lisible (ex. K7QM-2XPA-9TRB), saisissable à la main si le scan échoue. */
    @Column(nullable = false, unique = true, length = 20)
    private String code;

    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "order_id")
    private TicketOrder purchase;

    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "event_id")
    private Event event;

    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "ticket_type_id")
    private TicketType ticketType;

    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private TicketStatus status = TicketStatus.VALID;

    private Instant usedAt;
    private Long usedById;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();
}
