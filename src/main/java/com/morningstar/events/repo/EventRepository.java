package com.morningstar.events.repo;

import com.morningstar.events.domain.Enums.Category;
import com.morningstar.events.domain.Enums.EventStatus;
import com.morningstar.events.domain.Event;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EventRepository extends JpaRepository<Event, Long>, JpaSpecificationExecutor<Event> {
    Page<Event> findByOrganizerId(Long organizerId, Pageable pageable);
    List<Event> findByOrganizerId(Long organizerId);
    Page<Event> findByStatus(EventStatus status, Pageable pageable);
    long countByStatus(EventStatus status);

    @Query("""
            select e.id from Event e left join TicketType t on t.event = e
            where e.status = :status and e.published = true and e.startAt >= :now
            group by e.id order by coalesce(sum(t.sold), 0) desc, e.id desc
            """)
    List<Long> findPopularIds(@Param("status") EventStatus status, @Param("now") Instant now, Pageable pageable);

    @Query("""
            select e from Event e
            where e.status = :status and e.published = true and e.startAt >= :now and e.category in :categories
            order by e.startAt asc
            """)
    List<Event> findUpcomingByCategories(@Param("status") EventStatus status, @Param("now") Instant now,
                                         @Param("categories") Collection<Category> categories, Pageable pageable);

    @Query("""
            select e.organizer.id from Event e left join TicketType t on t.event = e
            where e.status = :status
            group by e.organizer.id order by coalesce(sum(t.sold), 0) desc
            """)
    List<Long> findPopularOrganizerIds(@Param("status") EventStatus status, Pageable pageable);
}
