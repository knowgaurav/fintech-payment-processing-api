package com.gaurav.payment.dto.transaction;

import com.gaurav.payment.entity.LedgerEntry;
import com.gaurav.payment.entity.LedgerEntryType;
import java.math.BigDecimal;
import java.time.Instant;

public record LedgerEntryResponse(
        Long id,
        String accountNumber,
        String customerCode,
        LedgerEntryType entryType,
        BigDecimal amount,
        String currency,
        BigDecimal balanceAfter,
        Instant createdAt
) {
    public static LedgerEntryResponse from(LedgerEntry entry) {
        return new LedgerEntryResponse(
                entry.getId(),
                entry.getAccount().getAccountNumber(),
                entry.getAccount().getCustomer().getCustomerCode(),
                entry.getEntryType(),
                entry.getAmount(),
                entry.getCurrency(),
                entry.getBalanceAfter(),
                entry.getCreatedAt()
        );
    }
}
