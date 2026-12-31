package com.gaurav.payment.controller;

import com.gaurav.payment.dto.common.PageResponse;
import com.gaurav.payment.dto.event.ConsumedPaymentEventResponse;
import com.gaurav.payment.service.ConsumedPaymentEventService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/payment-events")
@Tag(name = "Payment Event Audit", description = "Query consumed Kafka payment events stored in the idempotent audit log")
public class PaymentEventAuditController {

    private final ConsumedPaymentEventService consumedPaymentEventService;

    public PaymentEventAuditController(ConsumedPaymentEventService consumedPaymentEventService) {
        this.consumedPaymentEventService = consumedPaymentEventService;
    }

    @GetMapping
    @Operation(summary = "Get all consumed payment events (paginated)")
    public ResponseEntity<PageResponse<ConsumedPaymentEventResponse>> getAllEvents(Pageable pageable) {
        return ResponseEntity.ok(consumedPaymentEventService.getAllEvents(pageable));
    }

    @GetMapping("/{eventId}")
    @Operation(summary = "Get consumed payment event by event ID")
    public ResponseEntity<ConsumedPaymentEventResponse> getEventById(@PathVariable String eventId) {
        return ResponseEntity.ok(consumedPaymentEventService.getEventByEventId(eventId));
    }

    @GetMapping("/payment/{paymentReference}")
    @Operation(summary = "Get consumed events for a payment reference")
    public ResponseEntity<List<ConsumedPaymentEventResponse>> getEventsForPayment(
            @PathVariable String paymentReference
    ) {
        return ResponseEntity.ok(consumedPaymentEventService.getEventsByPaymentReference(paymentReference));
    }
}
