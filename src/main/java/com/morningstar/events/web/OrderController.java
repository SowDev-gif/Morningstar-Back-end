package com.morningstar.events.web;

import com.morningstar.events.domain.User;
import com.morningstar.events.dto.Dtos.*;
import com.morningstar.events.service.OrderService;
import com.morningstar.events.service.TicketService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class OrderController {
    private final OrderService orders;
    private final TicketService tickets;

    /** Header optionnel Idempotency-Key : rejouer la même requête retourne la même commande (pas de doublon). */
    @PostMapping("/api/orders")
    @ResponseStatus(HttpStatus.CREATED)
    public OrderDto create(@AuthenticationPrincipal User u, @Valid @RequestBody OrderRequest r,
                           @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return orders.create(u, r, key);
    }

    @GetMapping("/api/orders")
    public PageDto<OrderDto> mine(@AuthenticationPrincipal User u, @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "20") int size) {
        return orders.mine(u, page, size);
    }

    /** Le front interroge cette route pour savoir si le paiement a été confirmé (par webhook) : status = PAID. */
    @GetMapping("/api/orders/{reference}")
    public OrderDto get(@AuthenticationPrincipal User u, @PathVariable String reference) {
        return orders.get(u, reference);
    }

    /** Après avoir payé sur le lien de l'organisateur : déclare la référence de la transaction. */
    @PostMapping("/api/orders/{reference}/declare-payment")
    public OrderDto declarePayment(@AuthenticationPrincipal User u, @PathVariable String reference,
                                   @Valid @RequestBody DeclarePaymentRequest r) {
        return orders.declarePayment(u, reference, r);
    }

    @GetMapping("/api/tickets/{id}")
    public TicketDto ticket(@AuthenticationPrincipal User u, @PathVariable Long id) {
        return tickets.get(u, id);
    }

    @GetMapping(value = "/api/tickets/{id}/qr.png", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> qr(@AuthenticationPrincipal User u, @PathVariable Long id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(tickets.qrImage(u, id));
    }
}
