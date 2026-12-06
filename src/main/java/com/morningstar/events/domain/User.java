package com.morningstar.events.domain;

import com.morningstar.events.domain.Enums.Role;
import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "users")
@Getter @Setter @NoArgsConstructor
public class User {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(unique = true)
    private String googleSub;

    private String fullName;
    private String pictureUrl;
    private String organizationName;

    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private Role role = Role.CLIENT;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();
}
