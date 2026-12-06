package com.morningstar.events.domain;

import com.morningstar.events.domain.Enums.Category;
import com.morningstar.events.domain.Enums.EventStatus;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "events")
@Getter @Setter @NoArgsConstructor
public class Event {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "organizer_id")
    private User organizer;

    @Column(nullable = false, length = 150)
    private String title;

    @Column(nullable = false, columnDefinition = "text")
    private String description;

    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private Category category;

    @Column(nullable = false)
    private String city;

    @Column(nullable = false)
    private String venue;

    @Column(nullable = false)
    private Instant startAt;

    private Instant endAt;
    private String posterUrl;

    /** Lien de paiement de l'organisateur (Wave, Orange Money...) : l'argent va directement à l'organisateur. */
    @Column(length = 500)
    private String paymentLink;

    /** Consignes complémentaires (numéro, libellé à saisir...). */
    @Column(length = 500)
    private String paymentInstructions;
    private Integer capacity;

    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private EventStatus status = EventStatus.PENDING;

    private String rejectionReason;

    /** L'organisateur peut dépublier un événement approuvé. */
    @Column(nullable = false)
    private boolean published = true;

    /** Commission spécifique à cet événement (sinon commission par défaut de la plateforme). */
    @Column(precision = 5, scale = 2)
    private BigDecimal commissionPercent;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    private Instant reviewedAt;

    @OneToMany(mappedBy = "event", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("price ASC")
    private List<TicketType> ticketTypes = new ArrayList<>();
}
