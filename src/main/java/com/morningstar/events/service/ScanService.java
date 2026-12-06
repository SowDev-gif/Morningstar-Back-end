package com.morningstar.events.service;

import com.morningstar.events.domain.*;
import com.morningstar.events.domain.Enums.*;
import com.morningstar.events.dto.Dtos.*;
import com.morningstar.events.repo.EventRepository;
import com.morningstar.events.repo.ScanLogRepository;
import com.morningstar.events.repo.TicketRepository;
import com.morningstar.events.web.ApiException;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Contrôle d'accès. Deux modes d'entrée pour le même endpoint :
 *  - QR code scanné (contenu "MSE1.xxxx.sig", signature vérifiée) ;
 *  - code saisi à la main (secours si le scan ne fonctionne pas).
 * La validation est atomique : un billet ne peut jamais être accepté deux fois, même avec deux scanners simultanés.
 */
@Service
@RequiredArgsConstructor
public class ScanService {
    private final EventRepository events;
    private final TicketRepository tickets;
    private final ScanLogRepository logs;
    private final TicketService ticketService;

    /** @param consume false = simple vérification (ne marque pas le billet comme utilisé, pas de journal). */
    @Transactional
    public ScanResponse scan(User scanner, ScanRequest r, boolean consume) {
        Event event = events.findById(r.eventId()).orElseThrow(() -> ApiException.notFound("Événement introuvable"));
        if (scanner.getRole() != Role.ADMIN && !event.getOrganizer().getId().equals(scanner.getId())) {
            throw ApiException.forbidden("Vous ne contrôlez pas cet événement");
        }
        Long eventId = event.getId();
        ScanMethod method = r.method() != null ? r.method()
                : ((r.code().trim().startsWith("MSE1.") || r.code().trim().startsWith("MORNINGSTAR")) ? ScanMethod.QR : ScanMethod.MANUAL);

        Optional<String> code = ticketService.extractCode(r.code());
        if (code.isEmpty()) return reject(consume, eventId, null, scanner, method, r.code(), ScanResult.INVALID, "Code ou QR invalide", null);

        Ticket t = tickets.findByCode(code.get()).orElse(null);
        if (t == null) return reject(consume, eventId, null, scanner, method, r.code(), ScanResult.INVALID, "Billet inconnu", null);
        Long ticketId = t.getId();

        if (!t.getEvent().getId().equals(eventId)) {
            return reject(consume, eventId, ticketId, scanner, method, r.code(), ScanResult.WRONG_EVENT, "Ce billet est pour un autre événement", null);
        }
        if (t.getStatus() == TicketStatus.CANCELLED) {
            return reject(consume, eventId, ticketId, scanner, method, r.code(), ScanResult.CANCELLED, "Billet annulé ou remboursé", info(t));
        }
        if (t.getStatus() == TicketStatus.USED) {
            return reject(consume, eventId, ticketId, scanner, method, r.code(), ScanResult.ALREADY_USED, "Billet déjà utilisé", info(t));
        }
        if (!consume) {
            return new ScanResponse(ScanResult.VALID_ENTRY, "Billet valide (non encore utilisé)", info(t), null);
        }

        int updated = tickets.markUsed(ticketId, TicketStatus.USED, Instant.now(), scanner.getId(), TicketStatus.VALID);
        Ticket fresh = tickets.findById(ticketId).orElseThrow();
        if (updated == 0) { // un autre scan est passé juste avant
            return reject(true, eventId, ticketId, scanner, method, r.code(), ScanResult.ALREADY_USED, "Billet déjà utilisé", info(fresh));
        }
        log(eventId, ticketId, scanner, method, r.code(), ScanResult.VALID_ENTRY);
        return new ScanResponse(ScanResult.VALID_ENTRY, "Entrée validée", info(fresh), fresh.getUsedAt());
    }

    private ScanResponse reject(boolean consume, Long eventId, Long ticketId, User scanner, ScanMethod method,
                                String input, ScanResult result, String message, TicketInfo info) {
        if (consume) log(eventId, ticketId, scanner, method, input, result);
        Instant usedAt = null;
        if (result == ScanResult.ALREADY_USED && ticketId != null) {
            usedAt = tickets.findById(ticketId).map(Ticket::getUsedAt).orElse(null);
        }
        return new ScanResponse(result, message, info, usedAt);
    }

    private void log(Long eventId, Long ticketId, User scanner, ScanMethod method, String input, ScanResult result) {
        ScanLog l = new ScanLog();
        l.setEventId(eventId);
        l.setTicketId(ticketId);
        l.setScannedById(scanner.getId());
        l.setMethod(method);
        l.setResult(result);
        l.setCodeInput(input == null ? null : input.substring(0, Math.min(100, input.length())));
        logs.save(l);
    }

    private TicketInfo info(Ticket t) {
        User b = t.getPurchase().getBuyer();
        return new TicketInfo(t.getCode(), t.getTicketType().getName(), t.getTicketType().getKind(), b.getFullName(), b.getEmail());
    }
}
