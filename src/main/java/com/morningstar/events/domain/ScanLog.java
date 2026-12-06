package com.morningstar.events.domain;

import com.morningstar.events.domain.Enums.ScanMethod;
import com.morningstar.events.domain.Enums.ScanResult;
import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "scan_logs")
@Getter @Setter @NoArgsConstructor
public class ScanLog {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long eventId;

    private Long ticketId;

    @Column(nullable = false)
    private Long scannedById;

    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private ScanResult result;

    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private ScanMethod method;

    @Column(length = 100)
    private String codeInput;

    @Column(nullable = false)
    private Instant scannedAt = Instant.now();
}
