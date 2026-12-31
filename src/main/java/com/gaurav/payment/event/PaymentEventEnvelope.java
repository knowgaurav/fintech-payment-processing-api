package com.gaurav.payment.event;

import com.gaurav.payment.entity.Payment;
import com.gaurav.payment.entity.PaymentEventType;
import com.gaurav.payment.entity.PaymentMethod;
import com.gaurav.payment.entity.PaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentEventEnvelope(
        String eventId,
        PaymentEventType eventType,
        int schemaVersion,
        Instant occurredAt,
        Long paymentId,
        String paymentReference,
        String orderReference,
        String customerId,
        BigDecimal amount,
        String currency,
        PaymentMethod paymentMethod,
        PaymentStatus paymentStatus,
        int attemptNumber,
        String failureReason
) {
    public static final int CURRENT_SCHEMA_VERSION = 1;

    public static PaymentEventEnvelope from(Payment payment, PaymentEventType eventType, Instant occurredAt) {
        return new PaymentEventEnvelope(
                UUID.randomUUID().toString(),
                eventType,
                CURRENT_SCHEMA_VERSION,
                occurredAt,
                payment.getId(),
                payment.getPaymentReference(),
                payment.getOrderReference(),
                payment.getCustomerId(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getPaymentMethod(),
                payment.getStatus(),
                payment.getAttemptCount(),
                payment.getFailureReason()
        );
    }
}
