package com.morningstar.events.payment;

import com.morningstar.events.domain.Enums.OrderStatus;
import com.morningstar.events.repo.TicketOrderRepository;
import com.morningstar.events.service.PaymentService;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Libère les places des commandes non payées (ou non vérifiées) dans le délai imparti. */
@Component
@RequiredArgsConstructor
@Slf4j
public class OrderExpiryJob {
    private final TicketOrderRepository orders;
    private final PaymentService payments;

    @Scheduled(fixedDelay = 60_000)
    public void expireOverdueOrders() {
        for (OrderStatus status : List.of(OrderStatus.PENDING, OrderStatus.AWAITING_CONFIRMATION)) {
            for (Long id : orders.findExpiredIds(status, Instant.now())) {
                try {
                    payments.expireOne(id);
                } catch (Exception e) {
                    log.warn("Expiration de la commande {} impossible : {}", id, e.getMessage());
                }
            }
        }
    }
}
