package com.gaurav.payment.dto.transaction;

public record TransactionResult(
        LedgerTransactionResponse transaction,
        boolean replayed
) {
}
