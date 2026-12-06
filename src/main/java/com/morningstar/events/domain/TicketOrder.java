package com.morningstar.events.domain;

import com.morningstar.events.domain.Enums.OrderStatus;
import com.morningstar.events.domain.Enums.PaymentProvider;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "orders",
        uniqueConstraints = @UniqueConstraint(columnNames = {"buyer_id", "idempotency_key"}))
@Getter @Setter @NoArgsConstructor
public class TicketOrder {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String reference;

    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "buyer_id")
    private User buyer;

    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "event_id")
    private Event event;

    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private OrderStatus status = OrderStatus.PENDING;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmount;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal commissionAmount;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal organizerAmount;

    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private PaymentProvider paymentProvider;

    private String providerReference;

    @Column(length = 1000)
    private String paymentUrl;

    @Column(name = "idempotency_key")
    private String idempotencyKey;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    private Instant paidAt;

    /** Référence de la transaction déclarée par l'acheteur (paiement direct à l'organisateur). */
    @Column(length = 64)
    private String paymentReference;

    @Column(length = 30)
    private String payerPhone;

    private Instant declaredAt;

    @Column(length = 500)
    private String rejectionReason;
    private Instant expiresAt;

    @OneToMany(mappedBy = "purchase", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderItem> items = new ArrayList<>();
}
