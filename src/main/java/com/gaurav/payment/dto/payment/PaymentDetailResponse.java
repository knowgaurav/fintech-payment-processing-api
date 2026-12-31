package com.gaurav.payment.dto.payment;

import com.gaurav.payment.dto.transaction.LedgerTransactionResponse;
import com.gaurav.payment.entity.KycStatus;
import java.util.List;

public record PaymentDetailResponse(
        PaymentResponse payment,
        CustomerSummary customer,
        String sourceAccountNumber,
        String destinationAccountNumber,
        List<PaymentAttemptResponse> attempts,
        List<LedgerTransactionResponse> ledgerTransactions
) {
    public record CustomerSummary(
            String customerCode,
            String fullName,
            String email,
            KycStatus kycStatus
    ) {
    }
}
