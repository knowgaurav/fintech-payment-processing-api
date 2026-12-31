package com.gaurav.payment.service;

import com.gaurav.payment.config.KafkaProperties;
import com.gaurav.payment.config.OutboxProperties;
import com.gaurav.payment.entity.OutboxEvent;
import com.gaurav.payment.observability.PaymentMetrics;
import com.gaurav.payment.repository.OutboxEventRepository;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class OutboxEventProcessor {

    private static final Logger log = LoggerFactory.getLogger(OutboxEventProcessor.class);
    private static final int MAX_ERROR_LENGTH = 1000;

    private final OutboxEventRepository outboxEventRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final TransactionTemplate transactionTemplate;
    private final OutboxProperties outboxProperties;
    private final KafkaProperties kafkaProperties;
    private final PaymentMetrics paymentMetrics;

    public OutboxEventProcessor(
            OutboxEventRepository outboxEventRepository,
            KafkaTemplate<String, String> kafkaTemplate,
            TransactionTemplate transactionTemplate,
            OutboxProperties outboxProperties,
            KafkaProperties kafkaProperties,
            PaymentMetrics paymentMetrics
    ) {
        this.outboxEventRepository = outboxEventRepository;
        this.kafkaTemplate = kafkaTemplate;
        this.transactionTemplate = transactionTemplate;
        this.outboxProperties = outboxProperties;
        this.kafkaProperties = kafkaProperties;
        this.paymentMetrics = paymentMetrics;
    }

    @Scheduled(fixedDelayString = "${app.outbox.poll-interval-ms:1000}")
    public void pollAndPublish() {
        processPendingEvents();
    }

    public int processPendingEvents() {
        String leaseToken = UUID.randomUUID().toString();
        List<ClaimedOutboxEvent> claimed = claimBatch(leaseToken);
        if (claimed.isEmpty()) {
            return 0;
        }

        int publishedCount = 0;
        for (ClaimedOutboxEvent event : claimed) {
            if (publishAndConfirm(event, leaseToken)) {
                publishedCount++;
            }
        }
        return publishedCount;
    }

    private List<ClaimedOutboxEvent> claimBatch(String leaseToken) {
        List<ClaimedOutboxEvent> result = transactionTemplate.execute(status -> {
            Instant now = Instant.now();
            int reclaimed = outboxEventRepository.reclaimExpiredLeases(now);
            if (reclaimed > 0) {
                log.warn("Reclaimed {} expired outbox event leases", reclaimed);
            }

            List<OutboxEvent> candidates = outboxEventRepository.findClaimableBatch(now, outboxProperties.batchSize());
            if (candidates.isEmpty()) {
                return List.of();
            }

            List<Long> ids = candidates.stream().map(OutboxEvent::getId).toList();
            Instant leaseExpiresAt = now.plus(outboxProperties.leaseDuration());
            outboxEventRepository.claimEvents(ids, leaseToken, leaseExpiresAt, now);

            return candidates.stream()
                    .map(e -> new ClaimedOutboxEvent(
                            e.getId(),
                            e.getEventId(),
                            e.getAggregateId(),
                            e.getAggregateSequence(),
                            e.getEventType().name(),
                            e.getSchemaVersion(),
                            e.getPayload(),
                            e.getRetryCount()
                    ))
                    .toList();
        });
        return result != null ? result : List.of();
    }

    private boolean publishAndConfirm(ClaimedOutboxEvent event, String leaseToken) {
        try {
            ProducerRecord<String, String> record = new ProducerRecord<>(
                    kafkaProperties.topics().paymentEvents(),
                    event.aggregateId(),
                    event.payload()
            );
            record.headers().add("X-Event-Id", event.eventId().getBytes(StandardCharsets.UTF_8));
            record.headers().add("X-Event-Type", event.eventType().getBytes(StandardCharsets.UTF_8));
            record.headers().add("X-Schema-Version", String.valueOf(event.schemaVersion()).getBytes(StandardCharsets.UTF_8));
            record.headers().add("X-Aggregate-Sequence", String.valueOf(event.aggregateSequence()).getBytes(StandardCharsets.UTF_8));

            kafkaTemplate.send(record)
                    .get(outboxProperties.publishTimeout().toMillis(), TimeUnit.MILLISECONDS);

            Integer updated = transactionTemplate.execute(status ->
                    outboxEventRepository.markPublished(event.id(), leaseToken, Instant.now()));
            if (updated != null && updated == 1) {
                paymentMetrics.incrementOutboxPublished();
                log.debug("Published outbox eventId={} aggregateId={} seq={}",
                        event.eventId(), event.aggregateId(), event.aggregateSequence());
                return true;
            }
            log.warn("Skipped outbox publish confirmation for eventId={} because leaseToken was superseded",
                    event.eventId());
            return false;
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            paymentMetrics.incrementOutboxFailed();
            handlePublishFailure(event, leaseToken, ex);
            return false;
        }
    }

    private void handlePublishFailure(ClaimedOutboxEvent event, String leaseToken, Exception ex) {
        int nextRetryCount = event.retryCount() + 1;
        String errorMessage = truncateError(ex);
        Instant now = Instant.now();

        transactionTemplate.executeWithoutResult(status -> {
            if (nextRetryCount >= outboxProperties.maxRetries()) {
                int updated = outboxEventRepository.markFailed(
                        event.id(), leaseToken, nextRetryCount, errorMessage, now
                );
                if (updated == 1) {
                    log.error("Outbox eventId={} aggregateId={} exhausted {} retries and was marked FAILED: {}",
                            event.eventId(), event.aggregateId(), nextRetryCount, errorMessage);
                }
            } else {
                Duration backoff = calculateBackoff(nextRetryCount);
                Instant nextAttemptAt = now.plus(backoff);
                int updated = outboxEventRepository.markForRetry(
                        event.id(), leaseToken, nextRetryCount, nextAttemptAt, errorMessage, now
                );
                if (updated == 1) {
                    log.warn("Outbox publish failed for eventId={} (attempt {}/{}), scheduled retry at {}: {}",
                            event.eventId(), nextRetryCount, outboxProperties.maxRetries(), nextAttemptAt, errorMessage);
                }
            }
        });
    }

    Duration calculateBackoff(int retryCount) {
        long initialMs = outboxProperties.initialBackoff().toMillis();
        long maxMs = outboxProperties.maxBackoff().toMillis();
        long multiplier = 1L << Math.min(retryCount - 1, 10);
        long delayMs = Math.min(Math.multiplyExact(initialMs, multiplier), maxMs);
        return Duration.ofMillis(delayMs);
    }

    private String truncateError(Exception ex) {
        String message = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
        String full = ex.getClass().getSimpleName() + ": " + message;
        return full.length() > MAX_ERROR_LENGTH ? full.substring(0, MAX_ERROR_LENGTH) : full;
    }

    private record ClaimedOutboxEvent(
            Long id,
            String eventId,
            String aggregateId,
            long aggregateSequence,
            String eventType,
            int schemaVersion,
            String payload,
            int retryCount
    ) {
    }
}
