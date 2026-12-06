package com.morningstar.events.domain;

import com.morningstar.events.domain.Enums.TicketKind;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "ticket_types")
@Getter @Setter @NoArgsConstructor
public class TicketType {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "event_id")
    private Event event;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private TicketKind kind = TicketKind.STANDARD;

    /** Prix en FCFA (XOF). */
    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal price;

    @Column(nullable = false)
    private int quantity;

    /** Modifié uniquement par des UPDATE atomiques (jamais par l'entité) pour éviter la survente. */
    @Column(nullable = false, updatable = false)
    private int sold = 0;

    private Instant saleStart;
    private Instant saleEnd;

    @Column(nullable = false)
    private boolean salesEnabled = true;

    /** JSON de conception du billet (éditeur front : éléments, couleurs, polices, images...). */
    @Column(columnDefinition = "text")
    private String designJson;
}
