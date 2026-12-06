package com.morningstar.events.repo;

import com.morningstar.events.domain.ScanLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ScanLogRepository extends JpaRepository<ScanLog, Long> {
    Page<ScanLog> findByEventId(Long eventId, Pageable pageable);
}
