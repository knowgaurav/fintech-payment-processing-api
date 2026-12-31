package com.gaurav.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.gaurav.payment.config.KafkaProperties;
import com.gaurav.payment.config.OutboxProperties;
import com.gaurav.payment.entity.OutboxEvent;
import com.gaurav.payment.entity.PaymentEventType;
import com.gaurav.payment.observability.PaymentMetrics;
import com.gaurav.payment.repository.OutboxEventRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.lang.reflect.Field;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class OutboxEventProcessorTest {

    @Mock
    private OutboxEventRepository outboxEventRepository;
    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;
    @Mock
    private TransactionTemplate transactionTemplate;

    private SimpleMeterRegistry meterRegistry;
    private OutboxEventProcessor processor;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        var outboxProps = new OutboxProperties(
                true, 1000, 50, 3,
                Duration.ofSeconds(30), Duration.ofSeconds(5),
                Duration.ofMillis(500), Duration.ofSeconds(10)
        );
        var kafkaProps = new KafkaProperties(
                new KafkaProperties.Topics("payment-events", "payment-events-dlt"),
                new KafkaProperties.Consumer(new KafkaProperties.Retry(3, 200, 2.0, 2000))
        );
        processor = new OutboxEventProcessor(
                outboxEventRepository,
                kafkaTemplate,
                transactionTemplate,
                outboxProps,
                kafkaProps,
                new PaymentMetrics(meterRegistry)
        );
    }

    @Test
    void processPendingEvents_whenKafkaAckSucceeds_shouldMarkPublishedWithLeaseToken() throws Exception {
        OutboxEvent event = OutboxEvent.pending(
                "evt-1", "PAY-1", 1L, PaymentEventType.PAYMENT_CREATED, 1, "{\"eventId\":\"evt-1\"}", Instant.now()
        );
        setId(event, 10L);

        when(transactionTemplate.execute(any())).thenAnswer(inv -> {
            TransactionCallback<?> cb = inv.getArgument(0);
            return cb.doInTransaction(null);
        });
        when(outboxEventRepository.reclaimExpiredLeases(any())).thenReturn(0);
        when(outboxEventRepository.findClaimableBatch(any(), eq(50))).thenReturn(List.of(event));
        when(outboxEventRepository.claimEvents(anyList(), anyString(), any(), any())).thenReturn(1);
        when(kafkaTemplate.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.<SendResult<String, String>>completedFuture(null));
        when(outboxEventRepository.markPublished(eq(10L), anyString(), any())).thenReturn(1);

        int published = processor.processPendingEvents();

        assertThat(published).isEqualTo(1);
        assertThat(meterRegistry.get("payment.outbox.published").counter().count()).isEqualTo(1.0);
    }

    @Test
    void processPendingEvents_whenKafkaFailsBelowMaxRetries_shouldScheduleRetryBackoff() throws Exception {
        OutboxEvent event = OutboxEvent.pending(
                "evt-2", "PAY-2", 1L, PaymentEventType.PAYMENT_CREATED, 1, "{\"eventId\":\"evt-2\"}", Instant.now()
        );
        setId(event, 20L);

        when(transactionTemplate.execute(any())).thenAnswer(inv -> {
            TransactionCallback<?> cb = inv.getArgument(0);
            return cb.doInTransaction(null);
        });
        when(outboxEventRepository.reclaimExpiredLeases(any())).thenReturn(0);
        when(outboxEventRepository.findClaimableBatch(any(), anyInt())).thenReturn(List.of(event));
        when(outboxEventRepository.claimEvents(anyList(), anyString(), any(), any())).thenReturn(1);
        when(kafkaTemplate.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.failedFuture(new RuntimeException("Broker unavailable")));
        org.mockito.Mockito.doAnswer(inv -> {
            inv.getArgument(0, java.util.function.Consumer.class).accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());

        int published = processor.processPendingEvents();

        assertThat(published).isZero();
        verify(outboxEventRepository).markForRetry(eq(20L), anyString(), eq(1), any(), anyString(), any());
        assertThat(meterRegistry.get("payment.outbox.failed").counter().count()).isEqualTo(1.0);
    }

    @Test
    void calculateBackoff_shouldGrowExponentiallyAndCapAtMax() {
        assertThat(processor.calculateBackoff(1)).isEqualTo(Duration.ofMillis(500));
        assertThat(processor.calculateBackoff(2)).isEqualTo(Duration.ofMillis(1000));
        assertThat(processor.calculateBackoff(3)).isEqualTo(Duration.ofMillis(2000));
        assertThat(processor.calculateBackoff(10)).isEqualTo(Duration.ofSeconds(10));
    }

    private void setId(OutboxEvent event, Long id) throws Exception {
        Field idField = OutboxEvent.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(event, id);
    }
}
