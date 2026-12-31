package com.gaurav.payment.service;

import com.gaurav.payment.dto.transaction.DepositWithdrawRequest;
import com.gaurav.payment.dto.transaction.LedgerTransactionResponse;
import com.gaurav.payment.dto.transaction.SettlePaymentRequest;
import com.gaurav.payment.dto.transaction.TransactionResult;
import com.gaurav.payment.dto.transaction.TransferRequest;
import com.gaurav.payment.entity.Account;
import com.gaurav.payment.entity.AttemptStatus;
import com.gaurav.payment.entity.LedgerEntryType;
import com.gaurav.payment.entity.LedgerTransaction;
import com.gaurav.payment.entity.LedgerTransactionType;
import com.gaurav.payment.entity.Payment;
import com.gaurav.payment.entity.PaymentAttempt;
import com.gaurav.payment.entity.PaymentEventType;
import com.gaurav.payment.entity.PaymentStatus;
import com.gaurav.payment.exception.BadRequestException;
import com.gaurav.payment.exception.ConflictException;
import com.gaurav.payment.exception.DomainException;
import com.gaurav.payment.exception.ResourceNotFoundException;
import com.gaurav.payment.observability.PaymentMetrics;
import com.gaurav.payment.repository.AccountRepository;
import com.gaurav.payment.repository.LedgerTransactionRepository;
import com.gaurav.payment.repository.PaymentAttemptRepository;
import com.gaurav.payment.repository.PaymentRepository;
import java.math.BigDecimal;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class LedgerTransactionService {

    private static final Logger log = LoggerFactory.getLogger(LedgerTransactionService.class);
    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 128;

    private final AccountRepository accountRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentAttemptRepository paymentAttemptRepository;
    private final LedgerTransactionRepository ledgerTransactionRepository;
    private final OutboxEventWriter outboxEventWriter;
    private final TransactionFailureAuditService failureAuditService;
    private final RequestHashService requestHashService;
    private final TransactionTemplate readCommittedTxTemplate;
    private final PaymentMetrics paymentMetrics;

    public LedgerTransactionService(
            AccountRepository accountRepository,
            PaymentRepository paymentRepository,
            PaymentAttemptRepository paymentAttemptRepository,
            LedgerTransactionRepository ledgerTransactionRepository,
            OutboxEventWriter outboxEventWriter,
            TransactionFailureAuditService failureAuditService,
            RequestHashService requestHashService,
            PlatformTransactionManager transactionManager,
            PaymentMetrics paymentMetrics
    ) {
        this.accountRepository = accountRepository;
        this.paymentRepository = paymentRepository;
        this.paymentAttemptRepository = paymentAttemptRepository;
        this.ledgerTransactionRepository = ledgerTransactionRepository;
        this.outboxEventWriter = outboxEventWriter;
        this.failureAuditService = failureAuditService;
        this.requestHashService = requestHashService;
        this.readCommittedTxTemplate = new TransactionTemplate(transactionManager);
        this.readCommittedTxTemplate.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.paymentMetrics = paymentMetrics;
    }

    public TransactionResult deposit(DepositWithdrawRequest request, String rawIdempotencyKey) {
        String idempotencyKey = normalizeAndValidateIdempotencyKey(rawIdempotencyKey);
        String requestHash = requestHashService.hashDepositWithdraw("DEPOSIT", request);
        AtomicReference<FailedAuditContext> failedAudit = new AtomicReference<>();

        return executeWithPostRollbackAudit(failedAudit, () ->
                executeIdempotently(idempotencyKey, requestHash, () -> {
                    Account account = accountRepository.findByAccountNumberForUpdate(request.accountNumber().trim())
                            .orElseThrow(() -> new ResourceNotFoundException(
                                    "ACCOUNT_NOT_FOUND",
                                    "Account '%s' not found".formatted(request.accountNumber())
                            ));
                    try {
                        account.credit(request.amount());
                        accountRepository.saveAndFlush(account);

                        LedgerTransaction tx = LedgerTransaction.completed(
                                generateTxReference(),
                                LedgerTransactionType.DEPOSIT,
                                null,
                                null,
                                account,
                                request.amount(),
                                account.getCurrency(),
                                request.description() != null ? request.description() : "Account deposit",
                                idempotencyKey,
                                requestHash
                        );
                        tx.addEntry(account, LedgerEntryType.CREDIT, request.amount(), account.getBalance());
                        LedgerTransaction saved = ledgerTransactionRepository.saveAndFlush(tx);
                        initializeCustomerForMapping(account);
                        paymentMetrics.incrementLedgerTransactionsCompleted();
                        return LedgerTransactionResponse.from(saved);
                    } catch (DomainException ex) {
                        failedAudit.set(new FailedAuditContext(
                                LedgerTransactionType.DEPOSIT, null, null, account.getId(),
                                request.amount(), account.getCurrency(), request.description(), ex.getMessage()
                        ));
                        throw ex;
                    }
                })
        );
    }

    public TransactionResult withdraw(DepositWithdrawRequest request, String rawIdempotencyKey) {
        String idempotencyKey = normalizeAndValidateIdempotencyKey(rawIdempotencyKey);
        String requestHash = requestHashService.hashDepositWithdraw("WITHDRAW", request);
        AtomicReference<FailedAuditContext> failedAudit = new AtomicReference<>();

        return executeWithPostRollbackAudit(failedAudit, () ->
                executeIdempotently(idempotencyKey, requestHash, () -> {
                    Account account = accountRepository.findByAccountNumberForUpdate(request.accountNumber().trim())
                            .orElseThrow(() -> new ResourceNotFoundException(
                                    "ACCOUNT_NOT_FOUND",
                                    "Account '%s' not found".formatted(request.accountNumber())
                            ));
                    try {
                        account.debit(request.amount());
                        accountRepository.saveAndFlush(account);

                        LedgerTransaction tx = LedgerTransaction.completed(
                                generateTxReference(),
                                LedgerTransactionType.WITHDRAWAL,
                                null,
                                account,
                                null,
                                request.amount(),
                                account.getCurrency(),
                                request.description() != null ? request.description() : "Account withdrawal",
                                idempotencyKey,
                                requestHash
                        );
                        tx.addEntry(account, LedgerEntryType.DEBIT, request.amount(), account.getBalance());
                        LedgerTransaction saved = ledgerTransactionRepository.saveAndFlush(tx);
                        initializeCustomerForMapping(account);
                        paymentMetrics.incrementLedgerTransactionsCompleted();
                        return LedgerTransactionResponse.from(saved);
                    } catch (DomainException ex) {
                        failedAudit.set(new FailedAuditContext(
                                LedgerTransactionType.WITHDRAWAL, null, account.getId(), null,
                                request.amount(), account.getCurrency(), request.description(), ex.getMessage()
                        ));
                        throw ex;
                    }
                })
        );
    }

    public TransactionResult transfer(TransferRequest request, String rawIdempotencyKey) {
        String idempotencyKey = normalizeAndValidateIdempotencyKey(rawIdempotencyKey);
        String sourceNum = request.sourceAccountNumber().trim();
        String destNum = request.destinationAccountNumber().trim();
        if (sourceNum.equals(destNum)) {
            throw new BadRequestException(
                    "SAME_ACCOUNT_TRANSFER",
                    "Source and destination accounts must be different"
            );
        }

        String requestHash = requestHashService.hashTransfer(request);
        AtomicReference<FailedAuditContext> failedAudit = new AtomicReference<>();

        return executeWithPostRollbackAudit(failedAudit, () ->
                executeIdempotently(idempotencyKey, requestHash, () -> {
                    LockedAccountPair pair = lockAccountsInDeterministicOrder(sourceNum, destNum);
                    Account source = pair.source();
                    Account destination = pair.destination();

                    try {
                        validateMatchingCurrency(source, destination);
                        source.debit(request.amount());
                        destination.credit(request.amount());
                        accountRepository.saveAndFlush(source);
                        accountRepository.saveAndFlush(destination);

                        LedgerTransaction tx = LedgerTransaction.completed(
                                generateTxReference(),
                                LedgerTransactionType.TRANSFER,
                                null,
                                source,
                                destination,
                                request.amount(),
                                source.getCurrency(),
                                request.description() != null ? request.description() : "Account-to-account transfer",
                                idempotencyKey,
                                requestHash
                        );
                        tx.addEntry(source, LedgerEntryType.DEBIT, request.amount(), source.getBalance());
                        tx.addEntry(destination, LedgerEntryType.CREDIT, request.amount(), destination.getBalance());
                        LedgerTransaction saved = ledgerTransactionRepository.saveAndFlush(tx);

                        initializeCustomerForMapping(source);
                        initializeCustomerForMapping(destination);
                        paymentMetrics.incrementLedgerTransactionsCompleted();
                        log.info("Completed double-entry transfer ref={} from={} to={} amount={} {}",
                                saved.getTransactionReference(), source.getAccountNumber(),
                                destination.getAccountNumber(), saved.getAmount(), saved.getCurrency());
                        return LedgerTransactionResponse.from(saved);
                    } catch (DomainException ex) {
                        failedAudit.set(new FailedAuditContext(
                                LedgerTransactionType.TRANSFER, null, source.getId(), destination.getId(),
                                request.amount(), source.getCurrency(), request.description(), ex.getMessage()
                        ));
                        throw ex;
                    }
                })
        );
    }

    public TransactionResult settlePayment(
            String paymentReference,
            SettlePaymentRequest request,
            String rawIdempotencyKey
    ) {
        String idempotencyKey = normalizeAndValidateIdempotencyKey(rawIdempotencyKey);
        String sourceNum = request.sourceAccountNumber().trim();
        String destNum = request.destinationAccountNumber().trim();
        if (sourceNum.equals(destNum)) {
            throw new BadRequestException(
                    "SAME_ACCOUNT_TRANSFER",
                    "Source and destination accounts must be different"
            );
        }

        String requestHash = requestHashService.hashSettlement(paymentReference, request);
        AtomicReference<FailedAuditContext> failedAudit = new AtomicReference<>();

        return executeWithPostRollbackAudit(failedAudit, () ->
                executeIdempotently(idempotencyKey, requestHash, () -> {
                    Payment payment = paymentRepository.findByPaymentReferenceForUpdate(paymentReference)
                            .orElseThrow(() -> new ResourceNotFoundException(
                                    "PAYMENT_NOT_FOUND",
                                    "Payment with reference %s not found".formatted(paymentReference)
                            ));

                    LockedAccountPair pair = lockAccountsInDeterministicOrder(sourceNum, destNum);
                    Account source = pair.source();
                    Account destination = pair.destination();

                    try {
                        if (payment.getStatus() != PaymentStatus.CREATED && payment.getStatus() != PaymentStatus.PROCESSING) {
                            throw new ConflictException(
                                    "PAYMENT_SETTLEMENT_NOT_ALLOWED",
                                    "Payment %s in status %s cannot be settled".formatted(paymentReference, payment.getStatus())
                            );
                        }

                        validateMatchingCurrency(source, destination);
                        if (!source.getCurrency().equals(payment.getCurrency())) {
                            throw new BadRequestException(
                                    "CURRENCY_MISMATCH",
                                    "Account currency %s does not match payment currency %s"
                                            .formatted(source.getCurrency(), payment.getCurrency())
                            );
                        }

                        source.debit(payment.getAmount());
                        destination.credit(payment.getAmount());
                        accountRepository.saveAndFlush(source);
                        accountRepository.saveAndFlush(destination);

                        if (payment.getStatus() == PaymentStatus.CREATED) {
                            payment.transitionTo(PaymentStatus.PROCESSING, null);
                        }
                        PaymentEventType eventType = payment.transitionTo(PaymentStatus.SUCCESS, null);
                        payment.linkNormalizedRelations(source.getCustomer(), source, destination);
                        Payment savedPayment = paymentRepository.saveAndFlush(payment);

                        PaymentAttempt latestAttempt = paymentAttemptRepository
                                .findTopByPaymentIdOrderByAttemptNumberDesc(savedPayment.getId())
                                .orElseGet(() -> PaymentAttempt.create(
                                        savedPayment, savedPayment.getAttemptCount(), AttemptStatus.PROCESSING));
                        latestAttempt.updateStatus(AttemptStatus.SUCCESS, null);
                        paymentAttemptRepository.save(latestAttempt);

                        LedgerTransaction tx = LedgerTransaction.completed(
                                generateTxReference(),
                                LedgerTransactionType.PAYMENT_SETTLEMENT,
                                savedPayment,
                                source,
                                destination,
                                savedPayment.getAmount(),
                                savedPayment.getCurrency(),
                                request.description() != null
                                        ? request.description()
                                        : "Settlement for payment " + savedPayment.getPaymentReference(),
                                idempotencyKey,
                                requestHash
                        );
                        tx.addEntry(source, LedgerEntryType.DEBIT, savedPayment.getAmount(), source.getBalance());
                        tx.addEntry(destination, LedgerEntryType.CREDIT, savedPayment.getAmount(), destination.getBalance());
                        LedgerTransaction savedTx = ledgerTransactionRepository.saveAndFlush(tx);

                        // Persist outbox event inside the exact same ACID transaction as the ledger settlement
                        outboxEventWriter.recordPaymentEvent(savedPayment, eventType);

                        initializeCustomerForMapping(source);
                        initializeCustomerForMapping(destination);
                        paymentMetrics.incrementLedgerTransactionsCompleted();
                        paymentMetrics.incrementStatusTransition(PaymentStatus.SUCCESS.name());
                        return LedgerTransactionResponse.from(savedTx);
                    } catch (DomainException ex) {
                        failedAudit.set(new FailedAuditContext(
                                LedgerTransactionType.PAYMENT_SETTLEMENT, payment.getId(), source.getId(), destination.getId(),
                                payment.getAmount(), payment.getCurrency(), request.description(), ex.getMessage()
                        ));
                        throw ex;
                    }
                })
        );
    }

    public TransactionResult reverseTransaction(String transactionReference, String rawIdempotencyKey) {
        String idempotencyKey = normalizeAndValidateIdempotencyKey(rawIdempotencyKey);
        String requestHash = requestHashService.hashReversal(transactionReference);

        return executeIdempotently(idempotencyKey, requestHash, () -> {
            LedgerTransaction original = ledgerTransactionRepository
                    .findByTransactionReferenceForUpdate(transactionReference)
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "TRANSACTION_NOT_FOUND",
                            "Transaction '%s' not found".formatted(transactionReference)
                    ));

            original.markReversed();
            Long originalSourceId = original.getSourceAccount().getId();
            Long originalDestId = original.getDestinationAccount().getId();

            // Lock in deterministic ascending ID order to guarantee deadlock freedom
            Account first = lockAccountById(Math.min(originalSourceId, originalDestId));
            Account second = lockAccountById(Math.max(originalSourceId, originalDestId));
            Account refundSource = originalDestId.equals(first.getId()) ? first : second;
            Account refundDestination = originalSourceId.equals(first.getId()) ? first : second;

            refundSource.debit(original.getAmount());
            refundDestination.credit(original.getAmount());
            accountRepository.saveAndFlush(refundSource);
            accountRepository.saveAndFlush(refundDestination);
            ledgerTransactionRepository.saveAndFlush(original);

            LedgerTransaction reversalTx = LedgerTransaction.completed(
                    generateTxReference(),
                    LedgerTransactionType.REFUND,
                    original.getPayment(),
                    refundSource,
                    refundDestination,
                    original.getAmount(),
                    original.getCurrency(),
                    "Reversal of transaction " + original.getTransactionReference(),
                    idempotencyKey,
                    requestHash
            );
            reversalTx.addEntry(refundSource, LedgerEntryType.DEBIT, original.getAmount(), refundSource.getBalance());
            reversalTx.addEntry(refundDestination, LedgerEntryType.CREDIT, original.getAmount(), refundDestination.getBalance());
            LedgerTransaction saved = ledgerTransactionRepository.saveAndFlush(reversalTx);

            initializeCustomerForMapping(refundSource);
            initializeCustomerForMapping(refundDestination);
            if (saved.getPayment() != null) {
                saved.getPayment().getPaymentReference();
            }
            paymentMetrics.incrementLedgerTransactionsReversed();
            return LedgerTransactionResponse.from(saved);
        });
    }

    @Transactional(readOnly = true)
    public LedgerTransactionResponse getTransactionByReference(String transactionReference) {
        LedgerTransaction tx = ledgerTransactionRepository.findDetailedByTransactionReference(transactionReference)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "TRANSACTION_NOT_FOUND",
                        "Transaction '%s' not found".formatted(transactionReference)
                ));
        return LedgerTransactionResponse.from(tx);
    }

    /**
     * Records a FAILED attempt in a fresh REQUIRES_NEW transaction strictly AFTER the outer
     * transaction has rolled back and released its MySQL InnoDB row locks (avoiding FK lock waits).
     */
    private TransactionResult executeWithPostRollbackAudit(
            AtomicReference<FailedAuditContext> failedAudit,
            Supplier<TransactionResult> operation
    ) {
        try {
            return operation.get();
        } catch (DomainException ex) {
            FailedAuditContext audit = failedAudit.get();
            if (audit != null) {
                failureAuditService.recordFailedAttempt(
                        audit.type(),
                        audit.paymentId(),
                        audit.sourceAccountId(),
                        audit.destinationAccountId(),
                        audit.amount(),
                        audit.currency(),
                        audit.description(),
                        audit.failureReason()
                );
            }
            throw ex;
        }
    }

    private TransactionResult executeIdempotently(
            String idempotencyKey,
            String requestHash,
            Supplier<LedgerTransactionResponse> transactionalWork
    ) {
        if (idempotencyKey != null) {
            Optional<LedgerTransaction> existing = ledgerTransactionRepository.findDetailedByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) {
                return resolveReplay(existing.get(), idempotencyKey, requestHash);
            }
        }

        try {
            LedgerTransactionResponse created = readCommittedTxTemplate.execute(status -> transactionalWork.get());
            return new TransactionResult(created, false);
        } catch (DataIntegrityViolationException ex) {
            if (idempotencyKey != null) {
                Optional<LedgerTransaction> winner = ledgerTransactionRepository.findDetailedByIdempotencyKey(idempotencyKey);
                if (winner.isPresent()) {
                    return resolveReplay(winner.get(), idempotencyKey, requestHash);
                }
            }
            throw ex;
        }
    }

    private TransactionResult resolveReplay(
            LedgerTransaction existing,
            String idempotencyKey,
            String requestHash
    ) {
        if (existing.getRequestHash() != null && !existing.getRequestHash().equals(requestHash)) {
            paymentMetrics.incrementIdempotencyConflicts();
            throw new ConflictException(
                    "IDEMPOTENCY_KEY_CONFLICT",
                    "Idempotency-Key '%s' was already used with a different transaction payload"
                            .formatted(idempotencyKey)
            );
        }
        paymentMetrics.incrementIdempotentReplays();
        return new TransactionResult(LedgerTransactionResponse.from(existing), true);
    }

    /**
     * Acquires MySQL InnoDB row locks (SELECT ... FOR UPDATE) in strict ascending primary-key order.
     * Prevents circular lock-wait cycles (deadlocks) under concurrent bidirectional transfers (A->B and B->A).
     */
    private LockedAccountPair lockAccountsInDeterministicOrder(String sourceNum, String destNum) {
        Long sourceId = accountRepository.findIdByAccountNumber(sourceNum)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "ACCOUNT_NOT_FOUND",
                        "Source account '%s' not found".formatted(sourceNum)
                ));
        Long destId = accountRepository.findIdByAccountNumber(destNum)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "ACCOUNT_NOT_FOUND",
                        "Destination account '%s' not found".formatted(destNum)
                ));

        Long firstId = Math.min(sourceId, destId);
        Long secondId = Math.max(sourceId, destId);

        Account firstLocked = lockAccountById(firstId);
        Account secondLocked = lockAccountById(secondId);

        Account lockedSource = sourceId.equals(firstLocked.getId()) ? firstLocked : secondLocked;
        Account lockedDest = destId.equals(firstLocked.getId()) ? firstLocked : secondLocked;
        return new LockedAccountPair(lockedSource, lockedDest);
    }

    private Account lockAccountById(Long accountId) {
        return accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "ACCOUNT_NOT_FOUND",
                        "Account with id %d not found".formatted(accountId)
                ));
    }

    private void validateMatchingCurrency(Account source, Account destination) {
        if (!source.getCurrency().equals(destination.getCurrency())) {
            throw new BadRequestException(
                    "CURRENCY_MISMATCH",
                    "Currency mismatch between source account (%s) and destination account (%s)"
                            .formatted(source.getCurrency(), destination.getCurrency())
            );
        }
    }

    private void initializeCustomerForMapping(Account account) {
        account.getCustomer().getCustomerCode();
    }

    private String normalizeAndValidateIdempotencyKey(String rawKey) {
        if (rawKey == null) {
            return null;
        }
        String trimmed = rawKey.trim();
        if (trimmed.isEmpty()) {
            throw new BadRequestException(
                    "INVALID_IDEMPOTENCY_KEY",
                    "Idempotency-Key header must not be blank when provided"
            );
        }
        if (trimmed.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw new BadRequestException(
                    "INVALID_IDEMPOTENCY_KEY",
                    "Idempotency-Key header must not exceed %d characters".formatted(MAX_IDEMPOTENCY_KEY_LENGTH)
            );
        }
        return trimmed;
    }

    private String generateTxReference() {
        return "TXN-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase(Locale.ROOT);
    }

    private record LockedAccountPair(Account source, Account destination) {
    }

    private record FailedAuditContext(
            LedgerTransactionType type,
            Long paymentId,
            Long sourceAccountId,
            Long destinationAccountId,
            BigDecimal amount,
            String currency,
            String description,
            String failureReason
    ) {
    }
}
