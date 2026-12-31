package com.gaurav.payment.dto.payment;

public record PaymentCreationResult(
        PaymentResponse payment,
        boolean replayed
) {
}
