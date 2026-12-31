package com.gaurav.payment.dto.customer;

import java.math.BigDecimal;

public record CustomerPaymentSummary(
        long totalPayments,
        long successfulPayments,
        BigDecimal totalSettledAmount
) {
}
