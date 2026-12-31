package com.gaurav.payment.event;

import com.gaurav.payment.observability.PaymentMetrics;
import com.gaurav.payment.service.ConsumedPaymentEventService;
import java.nio.charset.StandardCharsets;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Component
public class PaymentEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(PaymentEventConsumer.class);

    private final JsonMapper jsonMapper;
    private final TransactionTemplate transactionTemplate;
    private final ConsumedPaymentEventService consumedPaymentEventService;
    private final PaymentMetrics paymentMetrics;

    public PaymentEventConsumer(
            JsonMapper jsonMapper,
            TransactionTemplate transactionTemplate,
            ConsumedPaymentEventService consumedPaymentEventService,
            PaymentMetrics paymentMetrics
    ) {
        this.jsonMapper = jsonMapper;
        this.transactionTemplate = transactionTemplate;
        this.consumedPaymentEventService = consumedPaymentEventService;
        this.paymentMetrics = paymentMetrics;
    }

    @KafkaListener(
            topics = "${app.kafka.topics.payment-events:payment-events}",
            groupId = "${spring.kafka.consumer.group-id:payment-event-audit-consumer}"
    )
    public void onPaymentEvent(ConsumerRecord<String, String> record) {
        String payload = record.value();
        PaymentEventEnvelope event = deserializeAndValidate(payload);

        Boolean inserted = transactionTemplate.execute(status ->
                consumedPaymentEventService.recordIfNew(
                        event,
                        payload,
                        record.topic(),
                        record.partition(),
                        record.offset()
                ));

        if (Boolean.TRUE.equals(inserted)) {
            paymentMetrics.incrementEventsConsumed();
            log.info("Consumed and audited payment eventId={} type={} paymentReference={} status={}",
                    event.eventId(), event.eventType(), event.paymentReference(), event.paymentStatus());
        } else {
            paymentMetrics.incrementEventsDuplicate();
            log.info("Skipped duplicate payment eventId={} paymentReference={}",
                    event.eventId(), event.paymentReference());
        }
    }

    @KafkaListener(
            topics = "${app.kafka.topics.payment-events-dlt:payment-events-dlt}",
            groupId = "${spring.kafka.consumer.group-id:payment-event-audit-consumer}-dlt"
    )
    public void onDeadLetter(ConsumerRecord<String, String> record) {
        String originalTopic = headerAsString(record, KafkaHeaders.DLT_ORIGINAL_TOPIC);
        String exceptionMessage = headerAsString(record, KafkaHeaders.DLT_EXCEPTION_MESSAGE);
        log.error("Received dead-letter record on topic={} key={} originalTopic={} reason={} payloadLength={}",
                record.topic(),
                record.key(),
                originalTopic,
                exceptionMessage,
                record.value() != null ? record.value().length() : 0);
        paymentMetrics.incrementEventsDeadLettered();
    }

    PaymentEventEnvelope deserializeAndValidate(String payload) {
        if (payload == null || payload.isBlank()) {
            throw new IllegalArgumentException("Payment event payload must not be blank");
        }
        final PaymentEventEnvelope event;
        try {
            event = jsonMapper.readValue(payload, PaymentEventEnvelope.class);
        } catch (JacksonException ex) {
            throw new IllegalArgumentException("Malformed PaymentEventEnvelope JSON", ex);
        }
        if (event.eventId() == null || event.eventId().isBlank()
                || event.eventType() == null
                || event.paymentReference() == null || event.paymentReference().isBlank()
                || event.orderReference() == null || event.orderReference().isBlank()
                || event.paymentStatus() == null
                || event.amount() == null
                || event.currency() == null || event.currency().isBlank()
                || event.occurredAt() == null) {
            throw new IllegalArgumentException("Missing required fields in PaymentEventEnvelope");
        }
        return event;
    }

    private String headerAsString(ConsumerRecord<String, String> record, String headerName) {
        Header header = record.headers().lastHeader(headerName);
        if (header == null || header.value() == null) {
            return "unknown";
        }
        return new String(header.value(), StandardCharsets.UTF_8);
    }
}
