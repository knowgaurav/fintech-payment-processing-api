package com.gaurav.payment.dto.customer;

import java.math.BigDecimal;

public record CurrencyBalanceSummary(
        String currency,
        long accountCount,
        BigDecimal totalBalance
) {
}
