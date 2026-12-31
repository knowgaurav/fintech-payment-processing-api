package com.gaurav.payment.dto.payment;

import com.gaurav.payment.entity.PaymentStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdatePaymentStatusRequest(
        @NotNull(message = "status is required")
        PaymentStatus status,

        @Size(max = 500, message = "failureReason must not exceed 500 characters")
        String failureReason
) {
}
