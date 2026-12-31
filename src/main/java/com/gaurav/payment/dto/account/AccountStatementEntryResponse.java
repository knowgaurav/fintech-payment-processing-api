package com.gaurav.payment.dto.account;

import com.gaurav.payment.entity.LedgerEntryType;
import com.gaurav.payment.entity.LedgerTransactionStatus;
import com.gaurav.payment.entity.LedgerTransactionType;
import java.math.BigDecimal;
import java.time.Instant;

public record AccountStatementEntryResponse(
        Long entryId,
        String transactionReference,
        LedgerTransactionType transactionType,
        LedgerTransactionStatus transactionStatus,
        LedgerEntryType entryType,
        BigDecimal amount,
        String currency,
        BigDecimal balanceAfter,
        String counterpartyAccountNumber,
        String paymentReference,
        String description,
        Instant createdAt
) {
}
