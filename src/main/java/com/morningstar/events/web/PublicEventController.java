package com.morningstar.events.web;

import com.morningstar.events.domain.Enums.Category;
import com.morningstar.events.domain.User;
import com.morningstar.events.dto.Dtos.*;
import com.morningstar.events.service.EventService;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class PublicEventController {
    private final EventService events;

    @GetMapping("/api/categories")
    public Category[] categories() {
        return Category.values();
    }

    @GetMapping("/api/events")
    public PageDto<EventDto> search(@RequestParam(required = false) Category category,
                                    @RequestParam(required = false) String city,
                                    @RequestParam(required = false) String q,
                                    @RequestParam(required = false) Instant from,
                                    @RequestParam(required = false) Instant to,
                                    @RequestParam(required = false) BigDecimal maxPrice,
                                    @RequestParam(defaultValue = "0") int page,
                                    @RequestParam(defaultValue = "12") int size) {
        return events.search(category, city, q, from, to, maxPrice, page, size).toDto();
    }

    @GetMapping("/api/events/popular")
    public List<EventDto> popular(@RequestParam(defaultValue = "8") int size) {
        return events.popular(size);
    }

    @GetMapping("/api/events/recommended")
    public List<EventDto> recommended(@AuthenticationPrincipal User user, @RequestParam(defaultValue = "8") int size) {
        return events.recommended(user, size);
    }

    @GetMapping("/api/organizers/popular")
    public List<OrganizerDto> popularOrganizers(@RequestParam(defaultValue = "8") int size) {
        return events.popularOrganizers(size);
    }

    @GetMapping("/api/events/{id}")
    public EventDto get(@PathVariable Long id, @AuthenticationPrincipal User user) {
        return events.getPublic(id, user);
    }

    @PostMapping("/api/events/{id}/report")
    @ResponseStatus(HttpStatus.CREATED)
    public void report(@PathVariable Long id, @AuthenticationPrincipal User user, @Valid @RequestBody ReportRequest req) {
        events.report(user, id, req.reason());
    }
}
