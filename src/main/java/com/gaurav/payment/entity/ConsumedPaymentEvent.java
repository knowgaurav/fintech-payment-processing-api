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
import java.math.BigDecimal;
import java.time.Instant;
import org.hibernate.annotations.CreationTimestamp;

@Entity
@Table(
        name = "consumed_payment_events",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_consumed_events_event_id", columnNames = "event_id")
        },
        indexes = {
                @Index(name = "idx_consumed_events_payment_ref", columnList = "payment_reference, consumed_at"),
                @Index(name = "idx_consumed_events_consumed_at", columnList = "consumed_at, id")
        }
)
public class ConsumedPaymentEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id", nullable = false, updatable = false, length = 36)
    private String eventId;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, updatable = false, length = 64)
    private PaymentEventType eventType;

    @Column(name = "payment_reference", nullable = false, updatable = false, length = 64)
    private String paymentReference;

    @Column(name = "order_reference", nullable = false, updatable = false, length = 100)
    private String orderReference;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status", nullable = false, updatable = false, length = 32)
    private PaymentStatus paymentStatus;

    @Column(name = "amount", nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false, updatable = false, length = 3)
    private String currency;

    @Column(name = "attempt_number", nullable = false, updatable = false)
    private int attemptNumber;

    @Column(name = "schema_version", nullable = false, updatable = false)
    private int schemaVersion;

    @Column(name = "payload", nullable = false, updatable = false, columnDefinition = "TEXT")
    private String payload;

    @Column(name = "topic", nullable = false, updatable = false, length = 128)
    private String topic;

    @Column(name = "kafka_partition", updatable = false)
    private Integer kafkaPartition;

    @Column(name = "kafka_offset", updatable = false)
    private Long kafkaOffset;

    @Column(name = "event_occurred_at", nullable = false, updatable = false)
    private Instant eventOccurredAt;

    @CreationTimestamp
    @Column(name = "consumed_at", nullable = false, updatable = false)
    private Instant consumedAt;

    protected ConsumedPaymentEvent() {
    }

    public Long getId() {
        return id;
    }

    public String getEventId() {
        return eventId;
    }

    public PaymentEventType getEventType() {
        return eventType;
    }

    public String getPaymentReference() {
        return paymentReference;
    }

    public String getOrderReference() {
        return orderReference;
    }

    public PaymentStatus getPaymentStatus() {
        return paymentStatus;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public int getAttemptNumber() {
        return attemptNumber;
    }

    public int getSchemaVersion() {
        return schemaVersion;
    }

    public String getPayload() {
        return payload;
    }

    public String getTopic() {
        return topic;
    }

    public Integer getKafkaPartition() {
        return kafkaPartition;
    }

    public Long getKafkaOffset() {
        return kafkaOffset;
    }

    public Instant getEventOccurredAt() {
        return eventOccurredAt;
    }

    public Instant getConsumedAt() {
        return consumedAt;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ConsumedPaymentEvent that
                && eventId != null
                && eventId.equals(that.getEventId());
    }

    @Override
    public int hashCode() {
        return eventId == null ? 0 : eventId.hashCode();
    }
}
