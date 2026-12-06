package com.morningstar.events.service;

import com.morningstar.events.domain.*;
import com.morningstar.events.domain.Enums.OrderStatus;
import com.morningstar.events.domain.Enums.TicketStatus;
import com.morningstar.events.dto.Dtos.*;
import com.morningstar.events.dto.Mapper;
import com.morningstar.events.repo.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StatsService {
    private final EventService eventService;
    private final EventRepository events;
    private final TicketRepository tickets;
    private final TicketOrderRepository orders;
    private final ScanLogRepository scanLogs;

    public EventStats eventStats(User user, Long eventId) {
        return compute(eventService.requireOwned(user, eventId));
    }

    /** Tableau de bord global de l'organisateur : somme de tous ses événements. */
    public EventStats dashboard(User user) {
        long sold = 0, available = 0, checked = 0;
        BigDecimal gross = BigDecimal.ZERO, net = BigDecimal.ZERO, commission = BigDecimal.ZERO;
        TreeMap<LocalDate, long[]> tix = new TreeMap<>();
        TreeMap<LocalDate, BigDecimal> rev = new TreeMap<>();
        for (Event e : events.findByOrganizerId(user.getId())) {
            EventStats s = compute(e);
            sold += s.ticketsSold();
            available += s.ticketsAvailable();
            checked += s.checkedIn();
            gross = gross.add(s.grossRevenue());
            net = net.add(s.netRevenue());
            commission = commission.add(s.platformCommission());
            for (DailySales d : s.salesByDay()) {
                tix.computeIfAbsent(d.day(), k -> new long[1])[0] += d.tickets();
                rev.merge(d.day(), d.revenue(), BigDecimal::add);
            }
        }
        List<DailySales> days = new ArrayList<>();
        tix.forEach((day, c) -> days.add(new DailySales(day, c[0], rev.get(day))));
        return new EventStats(null, sold, available, checked, gross, net, commission, days);
    }

    private EventStats compute(Event e) {
        Long id = e.getId();
        long sold = tickets.countByEventIdAndStatusNot(id, TicketStatus.CANCELLED);
        long checked = tickets.countByEventIdAndStatus(id, TicketStatus.USED);
        BigDecimal gross = nz(orders.sumTotalByEvent(id, OrderStatus.PAID));
        BigDecimal net = nz(orders.sumOrganizerByEvent(id, OrderStatus.PAID));
        long available = e.getTicketTypes().stream().mapToLong(t -> Math.max(0, t.getQuantity() - t.getSold())).sum();

        TreeMap<LocalDate, long[]> tix = new TreeMap<>();
        TreeMap<LocalDate, BigDecimal> rev = new TreeMap<>();
        for (TicketOrder o : orders.findByEventIdAndStatus(id, OrderStatus.PAID)) {
            if (o.getPaidAt() == null) continue;
            LocalDate day = o.getPaidAt().atZone(ZoneOffset.UTC).toLocalDate();
            tix.computeIfAbsent(day, k -> new long[1])[0] += o.getItems().stream().mapToLong(OrderItem::getQuantity).sum();
            rev.merge(day, o.getTotalAmount(), BigDecimal::add);
        }
        List<DailySales> days = new ArrayList<>();
        tix.forEach((day, c) -> days.add(new DailySales(day, c[0], rev.get(day))));
        return new EventStats(id, sold, available, checked, gross, net, gross.subtract(net), days);
    }

    // ---- Historique des transactions, participants, entrées d'un événement ----

    public PageDto<OrderDto> orders(User user, Long eventId, OrderStatus status, int page, int size) {
        eventService.requireOwned(user, eventId);
        PageRequest p = PageRequest.of(page, EventService.clamp(size), Sort.by(Sort.Direction.DESC, "createdAt"));
        return PageDto.of((status == null ? orders.findByEventId(eventId, p) : orders.findByEventIdAndStatus(eventId, status, p))
                .map(Mapper::order));
    }

    public PageDto<AttendeeDto> attendees(User user, Long eventId, int page, int size) {
        eventService.requireOwned(user, eventId);
        return PageDto.of(tickets.findByEventId(eventId,
                PageRequest.of(page, EventService.clamp(size), Sort.by("id"))).map(t -> {
            User b = t.getPurchase().getBuyer();
            return new AttendeeDto(t.getId(), t.getCode(), t.getStatus(), t.getTicketType().getName(),
                    b.getFullName(), b.getEmail(), t.getUsedAt());
        }));
    }

    public PageDto<ScanLogDto> scans(User user, Long eventId, int page, int size) {
        eventService.requireOwned(user, eventId);
        return PageDto.of(scanLogs.findByEventId(eventId,
                PageRequest.of(page, EventService.clamp(size), Sort.by(Sort.Direction.DESC, "scannedAt")))
                .map(l -> new ScanLogDto(l.getId(), l.getResult(), l.getMethod(), l.getCodeInput(), l.getTicketId(),
                        l.getScannedById(), l.getScannedAt())));
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
