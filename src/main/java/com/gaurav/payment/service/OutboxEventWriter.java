package com.gaurav.payment.service;

import com.gaurav.payment.entity.OutboxEvent;
import com.gaurav.payment.entity.Payment;
import com.gaurav.payment.entity.PaymentEventType;
import com.gaurav.payment.event.PaymentEventEnvelope;
import com.gaurav.payment.repository.OutboxEventRepository;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Component
public class OutboxEventWriter {

    private final OutboxEventRepository outboxEventRepository;
    private final JsonMapper jsonMapper;

    public OutboxEventWriter(OutboxEventRepository outboxEventRepository, JsonMapper jsonMapper) {
        this.outboxEventRepository = outboxEventRepository;
        this.jsonMapper = jsonMapper;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public OutboxEvent recordPaymentEvent(Payment payment, PaymentEventType eventType) {
        Instant now = Instant.now();
        PaymentEventEnvelope envelope = PaymentEventEnvelope.from(payment, eventType, now);
        String payload = jsonMapper.writeValueAsString(envelope);
        long nextSequence = outboxEventRepository.nextAggregateSequence(payment.getPaymentReference());

        OutboxEvent outboxEvent = OutboxEvent.pending(
                envelope.eventId(),
                payment.getPaymentReference(),
                nextSequence,
                eventType,
                envelope.schemaVersion(),
                payload,
                now
        );
        return outboxEventRepository.save(outboxEvent);
    }
}
