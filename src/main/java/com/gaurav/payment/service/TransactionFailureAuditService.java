package com.gaurav.payment.service;

import com.gaurav.payment.entity.Account;
import com.gaurav.payment.entity.LedgerTransaction;
import com.gaurav.payment.entity.LedgerTransactionType;
import com.gaurav.payment.entity.Payment;
import com.gaurav.payment.observability.PaymentMetrics;
import com.gaurav.payment.repository.AccountRepository;
import com.gaurav.payment.repository.LedgerTransactionRepository;
import com.gaurav.payment.repository.PaymentRepository;
import java.math.BigDecimal;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Separate Spring bean using REQUIRES_NEW so failed financial transaction attempts
 * are persisted durably even when the outer ACID transfer/settlement transaction rolls back.
 */
@Service
public class TransactionFailureAuditService {

    private static final Logger log = LoggerFactory.getLogger(TransactionFailureAuditService.class);

    private final LedgerTransactionRepository ledgerTransactionRepository;
    private final AccountRepository accountRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentMetrics paymentMetrics;

    public TransactionFailureAuditService(
            LedgerTransactionRepository ledgerTransactionRepository,
            AccountRepository accountRepository,
            PaymentRepository paymentRepository,
            PaymentMetrics paymentMetrics
    ) {
        this.ledgerTransactionRepository = ledgerTransactionRepository;
        this.accountRepository = accountRepository;
        this.paymentRepository = paymentRepository;
        this.paymentMetrics = paymentMetrics;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailedAttempt(
            LedgerTransactionType type,
            Long paymentId,
            Long sourceAccountId,
            Long destinationAccountId,
            BigDecimal amount,
            String currency,
            String description,
            String failureReason
    ) {
        Payment paymentRef = paymentId != null ? paymentRepository.getReferenceById(paymentId) : null;
        Account sourceRef = sourceAccountId != null ? accountRepository.getReferenceById(sourceAccountId) : null;
        Account destRef = destinationAccountId != null ? accountRepository.getReferenceById(destinationAccountId) : null;

        String txRef = "TXN-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16)
                .toUpperCase(Locale.ROOT);
        LedgerTransaction failedTx = LedgerTransaction.failed(
                txRef,
                type,
                paymentRef,
                sourceRef,
                destRef,
                amount,
                currency,
                description,
                failureReason
        );
        ledgerTransactionRepository.saveAndFlush(failedTx);
        paymentMetrics.incrementLedgerTransactionsFailed();
        log.warn("Recorded FAILED ledger transaction attempt reference={} type={} reason={}",
                txRef, type, failureReason);
    }
}
