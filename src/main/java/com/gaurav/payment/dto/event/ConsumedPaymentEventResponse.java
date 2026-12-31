package com.gaurav.payment.dto.event;

import com.gaurav.payment.entity.ConsumedPaymentEvent;
import com.gaurav.payment.entity.PaymentEventType;
import com.gaurav.payment.entity.PaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;

public record ConsumedPaymentEventResponse(
        Long id,
        String eventId,
        PaymentEventType eventType,
        String paymentReference,
        String orderReference,
        PaymentStatus paymentStatus,
        BigDecimal amount,
        String currency,
        int attemptNumber,
        int schemaVersion,
        String topic,
        Integer kafkaPartition,
        Long kafkaOffset,
        Instant eventOccurredAt,
        Instant consumedAt
) {
    public static ConsumedPaymentEventResponse from(ConsumedPaymentEvent event) {
        return new ConsumedPaymentEventResponse(
                event.getId(),
                event.getEventId(),
                event.getEventType(),
                event.getPaymentReference(),
                event.getOrderReference(),
                event.getPaymentStatus(),
                event.getAmount(),
                event.getCurrency(),
                event.getAttemptNumber(),
                event.getSchemaVersion(),
                event.getTopic(),
                event.getKafkaPartition(),
                event.getKafkaOffset(),
                event.getEventOccurredAt(),
                event.getConsumedAt()
        );
    }
}
