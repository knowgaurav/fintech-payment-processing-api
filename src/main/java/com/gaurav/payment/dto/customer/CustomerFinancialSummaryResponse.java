package com.gaurav.payment.dto.customer;

import com.gaurav.payment.entity.KycStatus;
import java.util.List;

public record CustomerFinancialSummaryResponse(
        String customerCode,
        String fullName,
        String email,
        KycStatus kycStatus,
        List<CurrencyBalanceSummary> balancesByCurrency,
        CustomerPaymentSummary paymentSummary
) {
}
