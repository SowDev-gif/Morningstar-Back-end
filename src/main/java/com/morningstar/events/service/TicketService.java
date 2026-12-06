package com.morningstar.events.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.morningstar.events.config.AppProperties;
import com.morningstar.events.domain.*;
import com.morningstar.events.domain.Enums.Role;
import com.morningstar.events.domain.Enums.TicketStatus;
import com.morningstar.events.dto.Dtos.TicketDto;
import com.morningstar.events.repo.TicketRepository;
import com.morningstar.events.web.ApiException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TicketService {
    private static final String ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"; // sans I, O, 0, 1
    private static final SecureRandom RNG = new SecureRandom();
    private static final String QR_PREFIX = "MSE1.";
    private static final String PAYLOAD_HEADER = "MORNINGSTAR";

    private final TicketRepository tickets;
    private final AppProperties props;

    /** Génère un billet (code unique + QR) par place achetée. Appelé uniquement après paiement confirmé côté serveur. */
    @Transactional
    public List<Ticket> issue(TicketOrder order) {
        List<Ticket> created = new ArrayList<>();
        for (OrderItem item : order.getItems()) {
            for (int i = 0; i < item.getQuantity(); i++) {
                Ticket t = new Ticket();
                t.setCode(newUniqueCode());
                t.setPurchase(order);
                t.setEvent(order.getEvent());
                t.setTicketType(item.getTicketType());
                created.add(tickets.save(t));
            }
        }
        return created;
    }

    private String newUniqueCode() {
        for (int attempt = 0; attempt < 10; attempt++) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 12; i++) {
                if (i > 0 && i % 4 == 0) sb.append('-');
                sb.append(ALPHABET.charAt(RNG.nextInt(ALPHABET.length())));
            }
            String code = sb.toString();
            if (!tickets.existsByCode(code)) return code;
        }
        throw new IllegalStateException("Impossible de générer un code de billet unique");
    }

    // ---------- QR code ----------

    /** Contenu encodé dans le QR : MSE1.<code>.<signature HMAC>. */
    /**
     * Contenu du QR code : les renseignements de l'acheteur, lisibles par n'importe quel lecteur, plus le code du
     * billet et une signature. Le serveur ne fait confiance qu'au code et à la signature : le nom et l'événement
     * sont affichés pour le confort du contrôleur mais la vérité vient toujours de la base de données.
     * Aucun email ni téléphone n'est inclus.
     */
    public String qrPayload(Ticket t) {
        String buyer = t.getPurchase().getBuyer().getFullName();
        return "MORNINGSTAR EVENTS\n"
                + "Billet: " + t.getCode() + "\n"
                + "Nom: " + clean(buyer == null || buyer.isBlank() ? "Participant" : buyer) + "\n"
                + "Evenement: " + clean(t.getEvent().getTitle()) + "\n"
                + "Categorie: " + clean(t.getTicketType().getName()) + "\n"
                + "Verif: " + sign(t.getCode());
    }

    private static String clean(String v) {
        String s = v.replaceAll("[\\r\\n]+", " ").trim();
        return s.length() > 32 ? s.substring(0, 32) : s;
    }

    /**
     * Accepte soit le contenu d'un QR (signature vérifiée), soit un code saisi à la main
     * (insensible à la casse, avec ou sans tirets). Retourne le code normalisé ou vide si invalide.
     */
    public Optional<String> extractCode(String input) {
        if (input == null) return Optional.empty();
        String s = input.trim();
        if (s.startsWith(PAYLOAD_HEADER)) {
            String code = null, verif = null;
            for (String line : s.split("\\R")) {
                if (line.startsWith("Billet:")) code = line.substring(7).trim();
                else if (line.startsWith("Verif:")) verif = line.substring(6).trim();
            }
            if (code == null || verif == null) return Optional.empty();
            Optional<String> normalized = normalize(code);
            if (normalized.isEmpty()) return Optional.empty();
            boolean ok = MessageDigest.isEqual(sign(normalized.get()).getBytes(StandardCharsets.UTF_8), verif.getBytes(StandardCharsets.UTF_8));
            return ok ? normalized : Optional.empty();
        }
        if (s.startsWith(QR_PREFIX)) { // ancien format, toujours accepté
            String[] parts = s.split("\\.");
            if (parts.length != 3) return Optional.empty();
            boolean ok = MessageDigest.isEqual(sign(parts[1]).getBytes(StandardCharsets.UTF_8),
                    parts[2].getBytes(StandardCharsets.UTF_8));
            return ok ? normalize(parts[1]) : Optional.empty();
        }
        return normalize(s);
    }

    private Optional<String> normalize(String raw) {
        String c = raw.toUpperCase().replaceAll("[^A-Z0-9]", "");
        if (c.length() != 12) return Optional.empty();
        return Optional.of(c.substring(0, 4) + "-" + c.substring(4, 8) + "-" + c.substring(8, 12));
    }

    private String sign(String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(props.ticketSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] h = mac.doFinal(code.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(h).substring(0, 16);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public byte[] qrPng(String payload, int size) {
        try {
            BitMatrix m = new QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, size, size,
                    Map.of(EncodeHintType.MARGIN, 1, EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M, EncodeHintType.CHARACTER_SET, "UTF-8"));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(m, "PNG", out);
            return out.toByteArray();
        } catch (WriterException | IOException e) {
            throw new IllegalStateException("Échec de génération du QR code", e);
        }
    }

    // ---------- Lecture ----------

    public TicketDto toDto(Ticket t) {
        Event e = t.getEvent();
        return new TicketDto(t.getId(), t.getCode(), qrPayload(t), t.getStatus(), e.getId(), e.getTitle(),
                e.getStartAt(), e.getVenue(), t.getTicketType().getName(), t.getTicketType().getKind(), t.getUsedAt(),
                t.getTicketType().getDesignJson(), t.getTicketType().getPrice(),
                t.getPurchase().getBuyer().getFullName());
    }

    @Transactional(readOnly = true)
    public List<TicketDto> mine(User user) {
        return tickets.findByPurchaseBuyerIdOrderByEventStartAtDesc(user.getId()).stream()
                .filter(t -> t.getStatus() != TicketStatus.CANCELLED).map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public TicketDto get(User user, Long id) {
        return toDto(accessible(user, id));
    }

    @Transactional(readOnly = true)
    public byte[] qrImage(User user, Long id) {
        return qrPng(qrPayload(accessible(user, id)), 400);
    }

    private Ticket accessible(User user, Long id) {
        Ticket t = tickets.findById(id).orElseThrow(() -> ApiException.notFound("Billet introuvable"));
        boolean buyer = t.getPurchase().getBuyer().getId().equals(user.getId());
        boolean organizer = t.getEvent().getOrganizer().getId().equals(user.getId());
        if (!buyer && !organizer && user.getRole() != Role.ADMIN) throw ApiException.forbidden("Accès refusé");
        return t;
    }
}
