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
        name = "accounts",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_accounts_number", columnNames = "account_number")
        },
        indexes = {
                @Index(name = "idx_accounts_customer_currency", columnList = "customer_id, currency"),
                @Index(name = "idx_accounts_status", columnList = "status")
        }
)
public class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_number", nullable = false, updatable = false, length = 64)
    private String accountNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", nullable = false, updatable = false, foreignKey = @ForeignKey(name = "fk_accounts_customer"))
    private Customer customer;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_type", nullable = false, length = 32)
    private AccountType accountType;

    @Column(name = "currency", nullable = false, updatable = false, length = 3)
    private String currency;

    @Column(name = "balance", nullable = false, precision = 19, scale = 2)
    private BigDecimal balance;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private AccountStatus status;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Account() {
    }

    public static Account open(
            String accountNumber,
            Customer customer,
            AccountType accountType,
            String currency,
            BigDecimal initialBalance
    ) {
        Objects.requireNonNull(accountNumber, "accountNumber must not be null");
        Objects.requireNonNull(customer, "customer must not be null");
        Objects.requireNonNull(accountType, "accountType must not be null");
        Objects.requireNonNull(currency, "currency must not be null");

        BigDecimal opening = initialBalance != null
                ? initialBalance.setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        if (opening.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Initial balance cannot be negative");
        }

        Account account = new Account();
        account.accountNumber = accountNumber.trim();
        account.customer = customer;
        account.accountType = accountType;
        account.currency = currency.trim().toUpperCase(Locale.ROOT);
        account.balance = opening;
        account.status = AccountStatus.ACTIVE;
        return account;
    }

    public void credit(BigDecimal amount) {
        requireActive();
        BigDecimal normalized = normalizePositiveAmount(amount);
        this.balance = this.balance.add(normalized);
    }

    public void debit(BigDecimal amount) {
        requireActive();
        BigDecimal normalized = normalizePositiveAmount(amount);
        if (this.balance.compareTo(normalized) < 0) {
            throw new ConflictException(
                    "INSUFFICIENT_FUNDS",
                    "Account %s has insufficient funds: available %s %s, required %s %s"
                            .formatted(accountNumber, this.balance, currency, normalized, currency)
            );
        }
        this.balance = this.balance.subtract(normalized);
    }

    public void changeStatus(AccountStatus targetStatus) {
        Objects.requireNonNull(targetStatus, "targetStatus must not be null");
        if (this.status == AccountStatus.CLOSED) {
            throw new ConflictException(
                    "ACCOUNT_CLOSED",
                    "Closed account %s cannot change status".formatted(accountNumber)
            );
        }
        if (targetStatus == AccountStatus.CLOSED && this.balance.compareTo(BigDecimal.ZERO) != 0) {
            throw new ConflictException(
                    "ACCOUNT_NON_ZERO_BALANCE",
                    "Account %s cannot be closed while balance is %s %s".formatted(accountNumber, this.balance, currency)
            );
        }
        this.status = targetStatus;
    }

    public void requireActive() {
        if (this.status != AccountStatus.ACTIVE) {
            throw new ConflictException(
                    "ACCOUNT_NOT_ACTIVE",
                    "Account %s is %s and cannot participate in transactions".formatted(accountNumber, this.status)
            );
        }
    }

    private BigDecimal normalizePositiveAmount(BigDecimal amount) {
        Objects.requireNonNull(amount, "amount must not be null");
        BigDecimal normalized = amount.setScale(2, RoundingMode.HALF_UP);
        if (normalized.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Transaction amount must be greater than zero");
        }
        return normalized;
    }

    public Long getId() {
        return id;
    }

    public String getAccountNumber() {
        return accountNumber;
    }

    public Customer getCustomer() {
        return customer;
    }

    public AccountType getAccountType() {
        return accountType;
    }

    public String getCurrency() {
        return currency;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public AccountStatus getStatus() {
        return status;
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
        return other instanceof Account that
                && accountNumber != null
                && accountNumber.equals(that.getAccountNumber());
    }

    @Override
    public int hashCode() {
        return accountNumber == null ? 0 : accountNumber.hashCode();
    }
}
