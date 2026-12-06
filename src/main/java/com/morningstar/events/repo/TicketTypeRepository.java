package com.morningstar.events.repo;

import com.morningstar.events.domain.TicketType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TicketTypeRepository extends JpaRepository<TicketType, Long> {

    /** Réservation atomique : retourne 0 si le stock est insuffisant (aucune survente possible). */
    @Modifying(flushAutomatically = true)
    @Query("update TicketType t set t.sold = t.sold + :qty where t.id = :id and t.sold + :qty <= t.quantity")
    int reserve(@Param("id") Long id, @Param("qty") int qty);

    @Modifying(flushAutomatically = true)
    @Query("update TicketType t set t.sold = t.sold - :qty where t.id = :id and t.sold >= :qty")
    int release(@Param("id") Long id, @Param("qty") int qty);
}
