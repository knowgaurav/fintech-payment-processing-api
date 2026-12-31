package com.gaurav.payment.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.gaurav.payment.entity.PaymentEventType;
import com.gaurav.payment.entity.PaymentMethod;
import com.gaurav.payment.entity.PaymentStatus;
import com.gaurav.payment.observability.PaymentMetrics;
import com.gaurav.payment.service.ConsumedPaymentEventService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.time.Instant;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class PaymentEventConsumerTest {

    @Mock
    private TransactionTemplate transactionTemplate;
    @Mock
    private ConsumedPaymentEventService consumedPaymentEventService;

    private JsonMapper jsonMapper;
    private SimpleMeterRegistry meterRegistry;
    private PaymentEventConsumer consumer;

    @BeforeEach
    void setUp() {
        jsonMapper = JsonMapper.builder().build();
        meterRegistry = new SimpleMeterRegistry();
        consumer = new PaymentEventConsumer(
                jsonMapper,
                transactionTemplate,
                consumedPaymentEventService,
                new PaymentMetrics(meterRegistry)
        );
    }

    @Test
    void onPaymentEvent_whenNew_shouldPersistAndIncrementConsumedCounter() {
        String json = validEventJson("evt-100");
        when(transactionTemplate.execute(any())).thenAnswer(inv -> {
            TransactionCallback<?> cb = inv.getArgument(0);
            return cb.doInTransaction(null);
        });
        when(consumedPaymentEventService.recordIfNew(any(), any(), any(), any(), any())).thenReturn(true);

        consumer.onPaymentEvent(new ConsumerRecord<>("payment-events", 0, 1L, "PAY-1", json));

        assertThat(meterRegistry.get("payment.events.consumed").counter().count()).isEqualTo(1.0);
        assertThat(meterRegistry.get("payment.events.duplicate").counter().count()).isZero();
    }

    @Test
    void onPaymentEvent_whenDuplicate_shouldSkipAndIncrementDuplicateCounter() {
        String json = validEventJson("evt-100");
        when(transactionTemplate.execute(any())).thenAnswer(inv -> {
            TransactionCallback<?> cb = inv.getArgument(0);
            return cb.doInTransaction(null);
        });
        when(consumedPaymentEventService.recordIfNew(any(), any(), any(), any(), any())).thenReturn(false);

        consumer.onPaymentEvent(new ConsumerRecord<>("payment-events", 0, 2L, "PAY-1", json));

        assertThat(meterRegistry.get("payment.events.duplicate").counter().count()).isEqualTo(1.0);
        assertThat(meterRegistry.get("payment.events.consumed").counter().count()).isZero();
    }

    @Test
    void onPaymentEvent_whenMalformedJson_shouldThrowIllegalArgumentExceptionForImmediateDlt() {
        var poison = new ConsumerRecord<>("payment-events", 0, 3L, "PAY-BAD", "{invalid-json");

        assertThatThrownBy(() -> consumer.onPaymentEvent(poison))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Malformed PaymentEventEnvelope JSON");
    }

    @Test
    void onPaymentEvent_whenMissingRequiredFields_shouldThrowIllegalArgumentException() {
        var incomplete = new ConsumerRecord<>(
                "payment-events", 0, 4L, "PAY-BAD",
                "{\"eventId\":\"evt-only\",\"schemaVersion\":1,\"attemptNumber\":1}"
        );

        assertThatThrownBy(() -> consumer.onPaymentEvent(incomplete))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Missing required fields");
    }

    private String validEventJson(String eventId) {
        var envelope = new PaymentEventEnvelope(
                eventId,
                PaymentEventType.PAYMENT_CREATED,
                1,
                Instant.now(),
                1L,
                "PAY-1",
                "ORD-1",
                "CUST-1",
                new BigDecimal("100.00"),
                "USD",
                PaymentMethod.CARD,
                PaymentStatus.CREATED,
                1,
                null
        );
        return jsonMapper.writeValueAsString(envelope);
    }
}
