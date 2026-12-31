package com.gaurav.payment.entity;

import com.gaurav.payment.exception.ConflictException;
import jakarta.persistence.CascadeType;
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
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.hibernate.annotations.CreationTimestamp;

@Entity
@Table(
        name = "ledger_transactions",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_ledger_tx_reference", columnNames = "transaction_reference"),
                @UniqueConstraint(name = "uk_ledger_tx_idempotency_key", columnNames = "idempotency_key")
        },
        indexes = {
                @Index(name = "idx_ledger_tx_payment", columnList = "payment_id"),
                @Index(name = "idx_ledger_tx_source_created", columnList = "source_account_id, created_at"),
                @Index(name = "idx_ledger_tx_dest_created", columnList = "destination_account_id, created_at")
        }
)
public class LedgerTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "transaction_reference", nullable = false, updatable = false, length = 64)
    private String transactionReference;

    @Enumerated(EnumType.STRING)
    @Column(name = "transaction_type", nullable = false, updatable = false, length = 32)
    private LedgerTransactionType transactionType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payment_id", updatable = false, foreignKey = @ForeignKey(name = "fk_ledger_tx_payment"))
    private Payment payment;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_account_id", updatable = false, foreignKey = @ForeignKey(name = "fk_ledger_tx_source_account"))
    private Account sourceAccount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "destination_account_id", updatable = false, foreignKey = @ForeignKey(name = "fk_ledger_tx_dest_account"))
    private Account destinationAccount;

    @Column(name = "amount", nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false, updatable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private LedgerTransactionStatus status;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "idempotency_key", updatable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "request_hash", updatable = false, length = 64)
    private String requestHash;

    @OneToMany(mappedBy = "transaction", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<LedgerEntry> entries = new ArrayList<>();

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected LedgerTransaction() {
    }

    public static LedgerTransaction completed(
            String transactionReference,
            LedgerTransactionType transactionType,
            Payment payment,
            Account sourceAccount,
            Account destinationAccount,
            BigDecimal amount,
            String currency,
            String description,
            String idempotencyKey,
            String requestHash
    ) {
        LedgerTransaction tx = base(
                transactionReference, transactionType, payment, sourceAccount, destinationAccount,
                amount, currency, LedgerTransactionStatus.COMPLETED, description, null, idempotencyKey, requestHash
        );
        return tx;
    }

    public static LedgerTransaction failed(
            String transactionReference,
            LedgerTransactionType transactionType,
            Payment payment,
            Account sourceAccount,
            Account destinationAccount,
            BigDecimal amount,
            String currency,
            String description,
            String failureReason
    ) {
        return base(
                transactionReference, transactionType, payment, sourceAccount, destinationAccount,
                amount, currency, LedgerTransactionStatus.FAILED, description, failureReason, null, null
        );
    }

    private static LedgerTransaction base(
            String transactionReference,
            LedgerTransactionType transactionType,
            Payment payment,
            Account sourceAccount,
            Account destinationAccount,
            BigDecimal amount,
            String currency,
            LedgerTransactionStatus status,
            String description,
            String failureReason,
            String idempotencyKey,
            String requestHash
    ) {
        Objects.requireNonNull(transactionReference, "transactionReference must not be null");
        Objects.requireNonNull(transactionType, "transactionType must not be null");
        Objects.requireNonNull(amount, "amount must not be null");
        Objects.requireNonNull(currency, "currency must not be null");

        LedgerTransaction tx = new LedgerTransaction();
        tx.transactionReference = transactionReference.trim();
        tx.transactionType = transactionType;
        tx.payment = payment;
        tx.sourceAccount = sourceAccount;
        tx.destinationAccount = destinationAccount;
        tx.amount = amount.setScale(2, RoundingMode.HALF_UP);
        tx.currency = currency.trim().toUpperCase(Locale.ROOT);
        tx.status = status;
        tx.description = description;
        tx.failureReason = failureReason;
        tx.idempotencyKey = idempotencyKey;
        tx.requestHash = requestHash;
        return tx;
    }

    public void addEntry(Account account, LedgerEntryType entryType, BigDecimal amount, BigDecimal balanceAfter) {
        this.entries.add(LedgerEntry.create(this, account, entryType, amount, this.currency, balanceAfter));
    }

    public void markReversed() {
        if (this.status != LedgerTransactionStatus.COMPLETED) {
            throw new ConflictException(
                    "TRANSACTION_REVERSAL_NOT_ALLOWED",
                    "Only COMPLETED transactions can be reversed; current status of %s is %s"
                            .formatted(transactionReference, this.status)
            );
        }
        if (this.sourceAccount == null || this.destinationAccount == null) {
            throw new ConflictException(
                    "TRANSACTION_REVERSAL_NOT_ALLOWED",
                    "Only two-sided account transfers or payment settlements can be reversed"
            );
        }
        this.status = LedgerTransactionStatus.REVERSED;
    }

    public Long getId() {
        return id;
    }

    public String getTransactionReference() {
        return transactionReference;
    }

    public LedgerTransactionType getTransactionType() {
        return transactionType;
    }

    public Payment getPayment() {
        return payment;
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

    public LedgerTransactionStatus getStatus() {
        return status;
    }

    public String getDescription() {
        return description;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public List<LedgerEntry> getEntries() {
        return Collections.unmodifiableList(entries);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof LedgerTransaction that
                && transactionReference != null
                && transactionReference.equals(that.getTransactionReference());
    }

    @Override
    public int hashCode() {
        return transactionReference == null ? 0 : transactionReference.hashCode();
    }
}
