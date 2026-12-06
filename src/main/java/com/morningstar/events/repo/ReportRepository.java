package com.morningstar.events.repo;

import com.morningstar.events.domain.Enums.ReportStatus;
import com.morningstar.events.domain.Report;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReportRepository extends JpaRepository<Report, Long> {
    Page<Report> findByStatus(ReportStatus status, Pageable pageable);
    long countByStatus(ReportStatus status);
    void deleteByEventId(Long eventId);
}
