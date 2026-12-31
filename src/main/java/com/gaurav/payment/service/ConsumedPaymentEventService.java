package com.gaurav.payment.service;

import com.gaurav.payment.dto.common.PageResponse;
import com.gaurav.payment.dto.event.ConsumedPaymentEventResponse;
import com.gaurav.payment.event.PaymentEventEnvelope;
import com.gaurav.payment.exception.ResourceNotFoundException;
import com.gaurav.payment.repository.ConsumedPaymentEventRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ConsumedPaymentEventService {

    private final JdbcTemplate jdbcTemplate;
    private final ConsumedPaymentEventRepository consumedPaymentEventRepository;

    public ConsumedPaymentEventService(
            JdbcTemplate jdbcTemplate,
            ConsumedPaymentEventRepository consumedPaymentEventRepository
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.consumedPaymentEventRepository = consumedPaymentEventRepository;
    }

    @Transactional
    public boolean recordIfNew(
            PaymentEventEnvelope event,
            String rawPayload,
            String topic,
            Integer partition,
            Long offset
    ) {
        Instant now = Instant.now();
        int inserted = jdbcTemplate.update(
                """
                INSERT IGNORE INTO consumed_payment_events (
                    event_id,
                    event_type,
                    payment_reference,
                    order_reference,
                    payment_status,
                    amount,
                    currency,
                    attempt_number,
                    schema_version,
                    payload,
                    topic,
                    kafka_partition,
                    kafka_offset,
                    event_occurred_at,
                    consumed_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                event.eventId(),
                event.eventType().name(),
                event.paymentReference(),
                event.orderReference(),
                event.paymentStatus().name(),
                event.amount(),
                event.currency(),
                event.attemptNumber(),
                event.schemaVersion(),
                rawPayload,
                topic,
                partition,
                offset,
                Timestamp.from(event.occurredAt()),
                Timestamp.from(now)
        );
        return inserted == 1;
    }

    @Transactional(readOnly = true)
    public PageResponse<ConsumedPaymentEventResponse> getAllEvents(Pageable pageable) {
        return PageResponse.from(
                consumedPaymentEventRepository.findAllByOrderByConsumedAtDescIdDesc(pageable)
                        .map(ConsumedPaymentEventResponse::from)
        );
    }

    @Transactional(readOnly = true)
    public ConsumedPaymentEventResponse getEventByEventId(String eventId) {
        return consumedPaymentEventRepository.findByEventId(eventId)
                .map(ConsumedPaymentEventResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "PAYMENT_EVENT_NOT_FOUND",
                        "Consumed payment event with eventId %s not found".formatted(eventId)
                ));
    }

    @Transactional(readOnly = true)
    public List<ConsumedPaymentEventResponse> getEventsByPaymentReference(String paymentReference) {
        return consumedPaymentEventRepository.findByPaymentReferenceOrderByConsumedAtAscIdAsc(paymentReference)
                .stream()
                .map(ConsumedPaymentEventResponse::from)
                .toList();
    }
}
