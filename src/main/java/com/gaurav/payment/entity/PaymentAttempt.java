package com.gaurav.payment.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(
        name = "payment_attempts",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_payment_attempts_payment_num", columnNames = {"payment_id", "attempt_number"})
        },
        indexes = {
                @Index(name = "idx_payment_attempts_reference", columnList = "payment_reference, attempt_number")
        }
)
public class PaymentAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_id", nullable = false, updatable = false, foreignKey = @ForeignKey(name = "fk_payment_attempts_payment"))
    private Payment payment;

    @Column(name = "payment_reference", nullable = false, updatable = false, length = 64)
    private String paymentReference;

    @Column(name = "attempt_number", nullable = false, updatable = false)
    private int attemptNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private AttemptStatus status;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PaymentAttempt() {
    }

    public static PaymentAttempt create(Payment payment, int attemptNumber, AttemptStatus initialStatus) {
        Objects.requireNonNull(payment, "payment must not be null");
        Objects.requireNonNull(initialStatus, "initialStatus must not be null");
        if (attemptNumber < 1) {
            throw new IllegalArgumentException("attemptNumber must be >= 1");
        }

        PaymentAttempt attempt = new PaymentAttempt();
        attempt.payment = payment;
        attempt.paymentReference = payment.getPaymentReference();
        attempt.attemptNumber = attemptNumber;
        attempt.status = initialStatus;
        return attempt;
    }

    public void updateStatus(AttemptStatus newStatus, String failureReason) {
        this.status = Objects.requireNonNull(newStatus, "newStatus must not be null");
        this.failureReason = (newStatus == AttemptStatus.FAILED) ? failureReason : null;
    }

    public Long getId() {
        return id;
    }

    public Payment getPayment() {
        return payment;
    }

    public String getPaymentReference() {
        return paymentReference;
    }

    public int getAttemptNumber() {
        return attemptNumber;
    }

    public AttemptStatus getStatus() {
        return status;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof PaymentAttempt that
                && paymentReference != null
                && paymentReference.equals(that.getPaymentReference())
                && attemptNumber == that.getAttemptNumber();
    }

    @Override
    public int hashCode() {
        return Objects.hash(paymentReference, attemptNumber);
    }
}
