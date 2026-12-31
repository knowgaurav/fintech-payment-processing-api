package com.gaurav.payment.entity;

import com.gaurav.payment.exception.ConflictException;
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
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(
        name = "payments",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_payments_reference", columnNames = "payment_reference"),
                @UniqueConstraint(name = "uk_payments_idempotency_key", columnNames = "idempotency_key")
        },
        indexes = {
                @Index(name = "idx_payments_order_reference", columnList = "order_reference"),
                @Index(name = "idx_payments_status_created", columnList = "status, created_at")
        }
)
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "payment_reference", nullable = false, updatable = false, length = 64)
    private String paymentReference;

    @Column(name = "order_reference", nullable = false, updatable = false, length = 100)
    private String orderReference;

    @Column(name = "customer_id", nullable = false, updatable = false, length = 100)
    private String customerId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_entity_id", foreignKey = @ForeignKey(name = "fk_payments_customer"))
    private Customer customerEntity;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_account_id", foreignKey = @ForeignKey(name = "fk_payments_source_account"))
    private Account sourceAccount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "destination_account_id", foreignKey = @ForeignKey(name = "fk_payments_destination_account"))
    private Account destinationAccount;

    @Column(name = "amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", nullable = false, length = 32)
    private PaymentMethod paymentMethod;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private PaymentStatus status;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "idempotency_key", updatable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "request_hash", updatable = false, length = 64)
    private String requestHash;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Payment() {
    }

    public static Payment create(
            String paymentReference,
            String orderReference,
            String customerId,
            BigDecimal amount,
            String currency,
            PaymentMethod paymentMethod,
            String idempotencyKey,
            String requestHash
    ) {
        Objects.requireNonNull(paymentReference, "paymentReference must not be null");
        Objects.requireNonNull(orderReference, "orderReference must not be null");
        Objects.requireNonNull(customerId, "customerId must not be null");
        Objects.requireNonNull(amount, "amount must not be null");
        Objects.requireNonNull(currency, "currency must not be null");
        Objects.requireNonNull(paymentMethod, "paymentMethod must not be null");

        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Payment amount must be greater than zero");
        }

        Payment payment = new Payment();
        payment.paymentReference = paymentReference.trim();
        payment.orderReference = orderReference.trim();
        payment.customerId = customerId.trim();
        payment.amount = amount.setScale(2, RoundingMode.HALF_UP);
        payment.currency = currency.trim().toUpperCase(Locale.ROOT);
        payment.paymentMethod = paymentMethod;
        payment.status = PaymentStatus.CREATED;
        payment.attemptCount = 1;
        payment.idempotencyKey = idempotencyKey;
        payment.requestHash = requestHash;
        return payment;
    }

    public PaymentEventType transitionTo(PaymentStatus targetStatus, String failureReason) {
        Objects.requireNonNull(targetStatus, "targetStatus must not be null");

        if (this.status == PaymentStatus.SUCCESS || this.status == PaymentStatus.CANCELLED) {
            throw new ConflictException(
                    "INVALID_PAYMENT_STATE_TRANSITION",
                    "Payment %s is in terminal status %s and cannot transition to %s"
                            .formatted(paymentReference, this.status, targetStatus)
            );
        }

        if (this.status == PaymentStatus.FAILED) {
            throw new ConflictException(
                    "INVALID_PAYMENT_STATE_TRANSITION",
                    "Failed payment %s cannot change status via status update; use the dedicated retry endpoint"
                            .formatted(paymentReference)
            );
        }

        boolean allowed = (this.status == PaymentStatus.CREATED
                && (targetStatus == PaymentStatus.PROCESSING || targetStatus == PaymentStatus.CANCELLED))
                || (this.status == PaymentStatus.PROCESSING
                && (targetStatus == PaymentStatus.SUCCESS || targetStatus == PaymentStatus.FAILED));

        if (!allowed) {
            throw new ConflictException(
                    "INVALID_PAYMENT_STATE_TRANSITION",
                    "Invalid payment status transition from %s to %s for payment %s"
                            .formatted(this.status, targetStatus, paymentReference)
            );
        }

        this.status = targetStatus;
        if (targetStatus == PaymentStatus.FAILED) {
            this.failureReason = (failureReason == null || failureReason.isBlank())
                    ? "Payment processing failed"
                    : failureReason.trim();
        } else {
            this.failureReason = null;
        }

        return targetStatus.toEventType();
    }

    public void startRetry(int maxAttempts) {
        if (this.status != PaymentStatus.FAILED) {
            throw new ConflictException(
                    "PAYMENT_RETRY_NOT_ALLOWED",
                    "Only FAILED payments can be retried; current status of payment %s is %s"
                            .formatted(paymentReference, this.status)
            );
        }
        if (this.attemptCount >= maxAttempts) {
            throw new ConflictException(
                    "PAYMENT_RETRY_LIMIT_EXCEEDED",
                    "Payment %s has reached the maximum allowed attempts (%d)"
                            .formatted(paymentReference, maxAttempts)
            );
        }
        this.attemptCount += 1;
        this.status = PaymentStatus.PROCESSING;
        this.failureReason = null;
    }

    public void linkNormalizedRelations(Customer customerEntity, Account sourceAccount, Account destinationAccount) {
        if (customerEntity != null) {
            this.customerEntity = customerEntity;
        }
        if (sourceAccount != null) {
            this.sourceAccount = sourceAccount;
        }
        if (destinationAccount != null) {
            this.destinationAccount = destinationAccount;
        }
    }

    public Long getId() {
        return id;
    }

    public String getPaymentReference() {
        return paymentReference;
    }

    public String getOrderReference() {
        return orderReference;
    }

    public String getCustomerId() {
        return customerId;
    }

    public Customer getCustomerEntity() {
        return customerEntity;
    }

    public Account getSourceAccount() {
        return sourceAccount;
    }

    public Account getDestinationAccount() {
        return destinationAccount;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public PaymentMethod getPaymentMethod() {
        return paymentMethod;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public int getAttemptCount() {
        return attemptCount;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public Long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Payment that
                && paymentReference != null
                && paymentReference.equals(that.getPaymentReference());
    }

    @Override
    public int hashCode() {
        return paymentReference == null ? 0 : paymentReference.hashCode();
    }
}
