package com.morningstar.events.web;

import com.morningstar.events.domain.User;
import com.morningstar.events.dto.Dtos.*;
import com.morningstar.events.service.ScanService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** Contrôle d'accès : "code" = contenu du QR scanné OU code du ticket saisi à la main. */
@RestController
@RequestMapping("/api/scan")
@RequiredArgsConstructor
public class ScanController {
    private final ScanService scans;

    /** Vérifie un billet sans le consommer. */
    @PostMapping("/verify")
    public ScanResponse verify(@AuthenticationPrincipal User u, @Valid @RequestBody ScanRequest r) {
        return scans.scan(u, r, false);
    }

    /** Valide l'entrée : le billet passe à USED, impossible de le réutiliser. */
    @PostMapping("/validate")
    public ScanResponse validate(@AuthenticationPrincipal User u, @Valid @RequestBody ScanRequest r) {
        return scans.scan(u, r, true);
    }
}
