package com.morningstar.events.dto;

import com.morningstar.events.domain.Enums.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;

public final class Dtos {
    private Dtos() {}

    // ---- Pagination / erreurs ----
    public record PageDto<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
        public static <T> PageDto<T> of(Page<T> p) {
            return new PageDto<>(p.getContent(), p.getNumber(), p.getSize(), p.getTotalElements(), p.getTotalPages());
        }
    }

    public record ErrorResponse(int status, String message, Map<String, String> errors) {}

    // ---- Auth / profil ----
    public record GoogleLoginRequest(@NotBlank String idToken) {}

    public record UserDto(Long id, String email, String fullName, String pictureUrl, Role role,
                          String organizationName, boolean enabled) {}

    public record AuthResponse(String token, UserDto user) {}

    public record OrganizerRequest(@NotBlank @Size(max = 120) String organizationName) {}

    // ---- Événements ----
    public record EventRequest(
            @NotBlank @Size(max = 150) String title,
            @NotBlank String description,
            @NotNull Category category,
            @NotBlank String city,
            @NotBlank String venue,
            @NotNull @Future Instant startAt,
            Instant endAt,
            String posterUrl,
            @Positive Integer capacity,
            @Size(max = 500) @Pattern(regexp = "^$|^https://\\S+$", message = "Le lien doit commencer par https://") String paymentLink,
            @Size(max = 500) String paymentInstructions) {}

    public record OrganizerDto(Long id, String name) {}

    public record TicketTypeRequest(
            @NotBlank String name,
            @NotNull TicketKind kind,
            @NotNull @PositiveOrZero BigDecimal price,
            @Min(1) int quantity,
            Instant saleStart,
            Instant saleEnd,
            Boolean salesEnabled,
            String designJson) {}

    public record TicketTypeDto(Long id, String name, TicketKind kind, BigDecimal price, int quantity, int sold,
                                int available, Instant saleStart, Instant saleEnd, boolean salesEnabled,
                                String designJson) {}

    public record EventDto(Long id, String title, String description, Category category, String city, String venue,
                           Instant startAt, Instant endAt, String posterUrl, Integer capacity, EventStatus status,
                           String rejectionReason, boolean published, OrganizerDto organizer,
                           BigDecimal minPrice, List<TicketTypeDto> ticketTypes, String paymentLink,
                           String paymentInstructions) {}

    public record RejectRequest(@NotBlank String reason) {}

    public record CommissionRequest(@NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal percent) {}

    public record EnabledRequest(boolean enabled) {}

    public record AdminLoginRequest(@NotBlank @Email String email, @NotBlank @Size(max = 200) String password) {}

    public record RoleRequest(@NotNull Role role) {}

    // ---- Commandes ----
    public record OrderItemRequest(@NotNull Long ticketTypeId, @Min(1) @Max(10) int quantity) {}

    public record OrderRequest(@NotEmpty @Valid List<OrderItemRequest> items, @NotNull PaymentProvider provider) {}

    public record OrderItemDto(String ticketTypeName, TicketKind kind, int quantity, BigDecimal unitPrice) {}

    public record OrderDto(Long id, String reference, OrderStatus status, Long eventId, String eventTitle,
                           String buyerName, String buyerEmail, BigDecimal total, BigDecimal commission,
                           PaymentProvider provider, String paymentUrl, Instant createdAt, Instant paidAt,
                           Instant expiresAt, List<OrderItemDto> items, String paymentInstructions,
                           String paymentReference, String payerPhone, String rejectionReason,
                           Instant declaredAt) {}

    /** L'acheteur déclare avoir payé via le lien de l'organisateur et fournit la référence de la transaction. */
    public record DeclarePaymentRequest(@NotBlank @Size(min = 4, max = 64) String transactionRef,
                                        @Size(max = 30) String payerPhone) {}

    // ---- Billets / scan ----
    public record TicketDto(Long id, String code, String qrPayload, TicketStatus status, Long eventId,
                            String eventTitle, Instant eventStart, String venue, String ticketTypeName,
                            TicketKind kind, Instant usedAt, String designJson, BigDecimal price,
                            String holderName) {}

    /** {@code code} = contenu lu dans le QR code OU code saisi à la main. */
    public record ScanRequest(@NotNull Long eventId, @NotBlank @Size(max = 600) String code, ScanMethod method) {}

    public record TicketInfo(String code, String ticketTypeName, TicketKind kind, String buyerName, String buyerEmail) {}

    public record ScanResponse(ScanResult result, String message, TicketInfo ticket, Instant usedAt) {}

    public record ScanLogDto(Long id, ScanResult result, ScanMethod method, String code, Long ticketId,
                             Long scannedById, Instant scannedAt) {}

    public record AttendeeDto(Long ticketId, String code, TicketStatus status, String ticketTypeName,
                              String buyerName, String buyerEmail, Instant usedAt) {}

    // ---- Statistiques ----
    public record DailySales(LocalDate day, long tickets, BigDecimal revenue) {}

    public record EventStats(Long eventId, long ticketsSold, long ticketsAvailable, long checkedIn,
                             BigDecimal grossRevenue, BigDecimal netRevenue, BigDecimal platformCommission,
                             List<DailySales> salesByDay) {}

    public record AdminStats(long users, long organizers, long eventsPending, long eventsApproved,
                             long eventsRejected, long ticketsSold, BigDecimal grossVolume,
                             BigDecimal commissionsEarned, long openReports) {}

    // ---- Signalements / fichiers ----
    public record ReportRequest(@NotBlank @Size(max = 2000) String reason) {}

    public record ReportDto(Long id, Long eventId, String eventTitle, String reporterEmail, String reason,
                            ReportStatus status, Instant createdAt) {}

    public record FileResponse(String url) {}
}
