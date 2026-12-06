package com.morningstar.events.repo;

import com.morningstar.events.domain.Enums.Category;
import com.morningstar.events.domain.Enums.OrderStatus;
import com.morningstar.events.domain.TicketOrder;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TicketOrderRepository extends JpaRepository<TicketOrder, Long> {
    Optional<TicketOrder> findByReference(String reference);
    Optional<TicketOrder> findByBuyerIdAndIdempotencyKey(Long buyerId, String key);
    Page<TicketOrder> findByBuyerId(Long buyerId, Pageable pageable);
    Page<TicketOrder> findByEventId(Long eventId, Pageable pageable);
    Page<TicketOrder> findByStatus(OrderStatus status, Pageable pageable);
    List<TicketOrder> findByEventIdAndStatus(Long eventId, OrderStatus status);
    Page<TicketOrder> findByEventIdAndStatus(Long eventId, OrderStatus status, Pageable pageable);
    Page<TicketOrder> findByEventOrganizerIdAndStatus(Long organizerId, OrderStatus status, Pageable pageable);
    boolean existsByEventIdAndPaymentReferenceAndStatusIn(Long eventId, String paymentReference,
                                                          java.util.Collection<OrderStatus> statuses);
    boolean existsByEventId(Long eventId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from TicketOrder o where o.reference = :ref")
    Optional<TicketOrder> lockByReference(@Param("ref") String reference);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from TicketOrder o where o.id = :id")
    Optional<TicketOrder> lockById(@Param("id") Long id);

    @Query("select o.id from TicketOrder o where o.status = :status and o.expiresAt < :now")
    List<Long> findExpiredIds(@Param("status") OrderStatus status, @Param("now") Instant now);

    @Query("select distinct o.event.category from TicketOrder o where o.buyer.id = :uid and o.status = :status")
    List<Category> findPurchasedCategories(@Param("uid") Long userId, @Param("status") OrderStatus status);

    @Query("select sum(o.totalAmount) from TicketOrder o where o.event.id = :eventId and o.status = :status")
    BigDecimal sumTotalByEvent(@Param("eventId") Long eventId, @Param("status") OrderStatus status);

    @Query("select sum(o.organizerAmount) from TicketOrder o where o.event.id = :eventId and o.status = :status")
    BigDecimal sumOrganizerByEvent(@Param("eventId") Long eventId, @Param("status") OrderStatus status);

    @Query("select sum(o.totalAmount) from TicketOrder o where o.status = :status")
    BigDecimal sumTotalAll(@Param("status") OrderStatus status);

    @Query("select sum(o.commissionAmount) from TicketOrder o where o.status = :status")
    BigDecimal sumCommissionAll(@Param("status") OrderStatus status);
}
