package com.morningstar.events.web;

import com.morningstar.events.domain.User;
import com.morningstar.events.dto.Dtos.*;
import com.morningstar.events.dto.Mapper;
import com.morningstar.events.service.AuthService;
import com.morningstar.events.service.TicketService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class AuthController {
    private final AuthService auth;
    private final TicketService tickets;

    /** Inscription + connexion via Google : le front envoie l'ID token Google, reçoit un JWT Morningstar. */
    @PostMapping("/api/auth/google")
    public AuthResponse google(@Valid @RequestBody GoogleLoginRequest req) {
        return auth.loginWithGoogle(req.idToken());
    }

    /** Super utilisateur : email + mot de passe (ADMIN_EMAILS / ADMIN_PASSWORD côté serveur). */
    @PostMapping("/api/auth/admin-login")
    public AuthResponse adminLogin(@Valid @RequestBody AdminLoginRequest req) {
        return auth.adminLogin(req.email(), req.password());
    }

    @GetMapping("/api/me")
    public UserDto me(@AuthenticationPrincipal User user) {
        return Mapper.user(user);
    }

    /** Un client devient organisateur (ses événements restent soumis à la validation d'un admin). */
    @PostMapping("/api/me/organizer")
    public UserDto becomeOrganizer(@AuthenticationPrincipal User user, @Valid @RequestBody OrganizerRequest req) {
        return auth.becomeOrganizer(user, req.organizationName());
    }

    @GetMapping("/api/me/tickets")
    public List<TicketDto> myTickets(@AuthenticationPrincipal User user) {
        return tickets.mine(user);
    }
}
