package com.gaurav.payment.dto.transaction;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SettlePaymentRequest(
        @NotBlank(message = "sourceAccountNumber is required")
        @Size(max = 64, message = "sourceAccountNumber must not exceed 64 characters")
        String sourceAccountNumber,

        @NotBlank(message = "destinationAccountNumber is required")
        @Size(max = 64, message = "destinationAccountNumber must not exceed 64 characters")
        String destinationAccountNumber,

        @Size(max = 500, message = "description must not exceed 500 characters")
        String description
) {
}
