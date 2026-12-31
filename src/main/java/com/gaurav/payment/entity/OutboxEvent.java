package com.gaurav.payment.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(
        name = "outbox_events",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_outbox_event_id", columnNames = "event_id"),
                @UniqueConstraint(name = "uk_outbox_aggregate_seq", columnNames = {"aggregate_id", "aggregate_sequence"})
        },
        indexes = {
                @Index(name = "idx_outbox_status_next_attempt", columnList = "status, next_attempt_at, id"),
                @Index(name = "idx_outbox_lease_expires", columnList = "status, lease_expires_at")
        }
)
public class OutboxEvent {

    public static final String AGGREGATE_TYPE_PAYMENT = "PAYMENT";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id", nullable = false, updatable = false, length = 36)
    private String eventId;

    @Column(name = "aggregate_type", nullable = false, updatable = false, length = 64)
    private String aggregateType;

    @Column(name = "aggregate_id", nullable = false, updatable = false, length = 64)
    private String aggregateId;

    @Column(name = "aggregate_sequence", nullable = false, updatable = false)
    private long aggregateSequence;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, updatable = false, length = 64)
    private PaymentEventType eventType;

    @Column(name = "schema_version", nullable = false, updatable = false)
    private int schemaVersion;

    @Column(name = "payload", nullable = false, updatable = false, columnDefinition = "TEXT")
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private OutboxStatus status;

    @Column(name = "retry_count", nullable = false)
    private int retryCount;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "lease_token", length = 64)
    private String leaseToken;

    @Column(name = "lease_expires_at")
    private Instant leaseExpiresAt;

    @Column(name = "last_error", length = 1000)
    private String lastError;

    @Column(name = "published_at")
    private Instant publishedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected OutboxEvent() {
    }

    public static OutboxEvent pending(
            String eventId,
            String aggregateId,
            long aggregateSequence,
            PaymentEventType eventType,
            int schemaVersion,
            String payload,
            Instant now
    ) {
        OutboxEvent event = new OutboxEvent();
        event.eventId = Objects.requireNonNull(eventId, "eventId must not be null");
        event.aggregateType = AGGREGATE_TYPE_PAYMENT;
        event.aggregateId = Objects.requireNonNull(aggregateId, "aggregateId must not be null");
        event.aggregateSequence = aggregateSequence;
        event.eventType = Objects.requireNonNull(eventType, "eventType must not be null");
        event.schemaVersion = schemaVersion;
        event.payload = Objects.requireNonNull(payload, "payload must not be null");
        event.status = OutboxStatus.PENDING;
        event.retryCount = 0;
        event.nextAttemptAt = Objects.requireNonNull(now, "now must not be null");
        return event;
    }

    public Long getId() {
        return id;
    }

    public String getEventId() {
        return eventId;
    }

    public String getAggregateType() {
        return aggregateType;
    }

    public String getAggregateId() {
        return aggregateId;
    }

    public long getAggregateSequence() {
        return aggregateSequence;
    }

    public PaymentEventType getEventType() {
        return eventType;
    }

    public int getSchemaVersion() {
        return schemaVersion;
    }

    public String getPayload() {
        return payload;
    }

    public OutboxStatus getStatus() {
        return status;
    }

    public int getRetryCount() {
        return retryCount;
    }

    public Instant getNextAttemptAt() {
        return nextAttemptAt;
    }

    public String getLeaseToken() {
        return leaseToken;
    }

    public Instant getLeaseExpiresAt() {
        return leaseExpiresAt;
    }

    public String getLastError() {
        return lastError;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof OutboxEvent that
                && eventId != null
                && eventId.equals(that.getEventId());
    }

    @Override
    public int hashCode() {
        return eventId == null ? 0 : eventId.hashCode();
    }
}
