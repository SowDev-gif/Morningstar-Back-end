package com.morningstar.events.repo;

import com.morningstar.events.domain.Enums.TicketStatus;
import com.morningstar.events.domain.Ticket;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TicketRepository extends JpaRepository<Ticket, Long> {
    Optional<Ticket> findByCode(String code);
    List<Ticket> findByPurchaseId(Long orderId);
    List<Ticket> findByPurchaseBuyerIdOrderByEventStartAtDesc(Long buyerId);
    Page<Ticket> findByEventId(Long eventId, Pageable pageable);
    long countByEventIdAndStatusNot(Long eventId, TicketStatus status);
    long countByEventIdAndStatus(Long eventId, TicketStatus status);
    long countByStatusNot(TicketStatus status);
    boolean existsByCode(String code);

    /**
     * Validation atomique d'un billet : une seule requête peut faire passer VALID -> USED.
     * Deux scans simultanés du même billet : un seul obtient 1, l'autre obtient 0.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Ticket t set t.status = :newStatus, t.usedAt = :now, t.usedById = :userId "
            + "where t.id = :id and t.status = :expected")
    int markUsed(@Param("id") Long id, @Param("newStatus") TicketStatus newStatus, @Param("now") Instant now,
                 @Param("userId") Long userId, @Param("expected") TicketStatus expected);
}
