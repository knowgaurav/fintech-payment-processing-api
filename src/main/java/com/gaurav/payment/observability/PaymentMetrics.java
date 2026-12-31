package com.gaurav.payment.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

@Component
public class PaymentMetrics {

    private final Counter paymentsCreated;
    private final Counter paymentsIdempotentReplays;
    private final Counter paymentsIdempotencyConflicts;
    private final Counter paymentsRetried;
    private final Counter outboxEventsPublished;
    private final Counter outboxEventsFailed;
    private final Counter eventsConsumed;
    private final Counter eventsDuplicate;
    private final Counter eventsDeadLettered;
    private final Counter ledgerTransactionsCompleted;
    private final Counter ledgerTransactionsFailed;
    private final Counter ledgerTransactionsReversed;
    private final Timer paymentCreationDuration;
    private final MeterRegistry meterRegistry;

    public PaymentMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
        this.paymentsCreated = Counter.builder("payment.created")
                .description("Total number of newly created payments")
                .register(meterRegistry);
        this.paymentsIdempotentReplays = Counter.builder("payment.idempotency.replayed")
                .description("Total number of idempotent payment creation replays")
                .register(meterRegistry);
        this.paymentsIdempotencyConflicts = Counter.builder("payment.idempotency.conflicts")
                .description("Total number of idempotency key payload conflicts")
                .register(meterRegistry);
        this.paymentsRetried = Counter.builder("payment.retried")
                .description("Total number of failed payment retry attempts initiated")
                .register(meterRegistry);
        this.outboxEventsPublished = Counter.builder("payment.outbox.published")
                .description("Total number of outbox events published to Kafka")
                .register(meterRegistry);
        this.outboxEventsFailed = Counter.builder("payment.outbox.failed")
                .description("Total number of outbox publish failures")
                .register(meterRegistry);
        this.eventsConsumed = Counter.builder("payment.events.consumed")
                .description("Total number of unique payment events persisted to audit log")
                .register(meterRegistry);
        this.eventsDuplicate = Counter.builder("payment.events.duplicate")
                .description("Total number of duplicate payment events skipped by idempotent consumer")
                .register(meterRegistry);
        this.eventsDeadLettered = Counter.builder("payment.events.dlt")
                .description("Total number of payment events routed to the Dead Letter Topic")
                .register(meterRegistry);
        this.ledgerTransactionsCompleted = Counter.builder("ledger.transactions.completed")
                .description("Total number of completed ACID ledger transactions")
                .register(meterRegistry);
        this.ledgerTransactionsFailed = Counter.builder("ledger.transactions.failed")
                .description("Total number of rolled-back ledger transaction attempts")
                .register(meterRegistry);
        this.ledgerTransactionsReversed = Counter.builder("ledger.transactions.reversed")
                .description("Total number of reversed ledger transactions")
                .register(meterRegistry);
        this.paymentCreationDuration = Timer.builder("payment.creation.duration")
                .description("Duration of payment creation operations")
                .register(meterRegistry);
    }

    public <T> T recordPaymentCreation(Supplier<T> operation) {
        return paymentCreationDuration.record(operation);
    }

    public void incrementPaymentsCreated() {
        paymentsCreated.increment();
    }

    public void incrementIdempotentReplays() {
        paymentsIdempotentReplays.increment();
    }

    public void incrementIdempotencyConflicts() {
        paymentsIdempotencyConflicts.increment();
    }

    public void incrementPaymentsRetried() {
        paymentsRetried.increment();
    }

    public void incrementStatusTransition(String targetStatus) {
        Counter.builder("payment.status.transitions")
                .description("Total number of payment status transitions")
                .tag("status", targetStatus)
                .register(meterRegistry)
                .increment();
    }

    public void incrementOutboxPublished() {
        outboxEventsPublished.increment();
    }

    public void incrementOutboxFailed() {
        outboxEventsFailed.increment();
    }

    public void incrementEventsConsumed() {
        eventsConsumed.increment();
    }

    public void incrementEventsDuplicate() {
        eventsDuplicate.increment();
    }

    public void incrementEventsDeadLettered() {
        eventsDeadLettered.increment();
    }

    public void incrementLedgerTransactionsCompleted() {
        ledgerTransactionsCompleted.increment();
    }

    public void incrementLedgerTransactionsFailed() {
        ledgerTransactionsFailed.increment();
    }

    public void incrementLedgerTransactionsReversed() {
        ledgerTransactionsReversed.increment();
    }
}
