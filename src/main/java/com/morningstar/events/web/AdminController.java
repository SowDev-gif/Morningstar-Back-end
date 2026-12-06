package com.morningstar.events.web;

import com.morningstar.events.domain.Enums.*;
import com.morningstar.events.domain.User;
import com.morningstar.events.dto.Dtos.*;
import com.morningstar.events.service.AdminService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** Panneau du super utilisateur (rôle ADMIN requis, voir SecurityConfig). */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {
    private final AdminService admin;

    @GetMapping("/stats")
    public AdminStats stats() { return admin.stats(); }

    // ---- Utilisateurs ----
    @GetMapping("/users")
    public PageDto<UserDto> users(@RequestParam(required = false) Role role, @RequestParam(required = false) String q,
                                  @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return admin.users(role, q, page, size);
    }

    @PatchMapping("/users/{id}/enabled")
    public UserDto enabled(@AuthenticationPrincipal User me, @PathVariable Long id, @RequestBody EnabledRequest r) {
        return admin.setEnabled(me, id, r.enabled());
    }

    @PutMapping("/users/{id}/role")
    public UserDto role(@AuthenticationPrincipal User me, @PathVariable Long id, @Valid @RequestBody RoleRequest r) {
        return admin.setRole(me, id, r.role());
    }

    // ---- Validation des événements ----
    @GetMapping("/events")
    public PageDto<EventDto> events(@RequestParam(required = false) EventStatus status,
                                    @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return admin.events(status, page, size);
    }

    @PostMapping("/events/{id}/approve")
    public EventDto approve(@PathVariable Long id) { return admin.approve(id); }

    @PostMapping("/events/{id}/reject")
    public EventDto reject(@PathVariable Long id, @Valid @RequestBody RejectRequest r) { return admin.reject(id, r.reason()); }

    @PutMapping("/events/{id}/commission")
    public EventDto commission(@PathVariable Long id, @Valid @RequestBody CommissionRequest r) {
        return admin.setCommission(id, r.percent());
    }

    // ---- Transactions / remboursements ----
    @GetMapping("/transactions")
    public PageDto<OrderDto> transactions(@RequestParam(required = false) OrderStatus status,
                                          @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return admin.transactions(status, page, size);
    }

    @PostMapping("/orders/{id}/refund")
    public OrderDto refund(@PathVariable Long id) { return admin.refund(id); }

    // ---- Signalements ----
    @GetMapping("/reports")
    public PageDto<ReportDto> reports(@RequestParam(required = false) ReportStatus status,
                                      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return admin.reports(status, page, size);
    }

    @PostMapping("/reports/{id}/resolve")
    public ReportDto resolve(@PathVariable Long id) { return admin.resolveReport(id); }
}
