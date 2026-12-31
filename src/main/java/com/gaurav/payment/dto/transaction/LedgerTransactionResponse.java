package com.gaurav.payment.dto.transaction;

import com.gaurav.payment.entity.LedgerTransaction;
import com.gaurav.payment.entity.LedgerTransactionStatus;
import com.gaurav.payment.entity.LedgerTransactionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record LedgerTransactionResponse(
        Long id,
        String transactionReference,
        LedgerTransactionType transactionType,
        LedgerTransactionStatus status,
        String paymentReference,
        String sourceAccountNumber,
        String destinationAccountNumber,
        BigDecimal amount,
        String currency,
        String description,
        String failureReason,
        List<LedgerEntryResponse> entries,
        Instant createdAt
) {
    public static LedgerTransactionResponse from(LedgerTransaction tx) {
        return new LedgerTransactionResponse(
                tx.getId(),
                tx.getTransactionReference(),
                tx.getTransactionType(),
                tx.getStatus(),
                tx.getPayment() != null ? tx.getPayment().getPaymentReference() : null,
                tx.getSourceAccount() != null ? tx.getSourceAccount().getAccountNumber() : null,
                tx.getDestinationAccount() != null ? tx.getDestinationAccount().getAccountNumber() : null,
                tx.getAmount(),
                tx.getCurrency(),
                tx.getDescription(),
                tx.getFailureReason(),
                tx.getEntries().stream().map(LedgerEntryResponse::from).toList(),
                tx.getCreatedAt()
        );
    }
}
