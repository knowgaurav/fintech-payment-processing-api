package com.gaurav.payment.dto.transaction;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record DepositWithdrawRequest(
        @NotBlank(message = "accountNumber is required")
        @Size(max = 64, message = "accountNumber must not exceed 64 characters")
        String accountNumber,

        @NotNull(message = "amount is required")
        @DecimalMin(value = "0.01", message = "amount must be greater than or equal to 0.01")
        @Digits(integer = 17, fraction = 2, message = "amount must have at most 17 integer digits and 2 fractional digits")
        BigDecimal amount,

        @Size(max = 500, message = "description must not exceed 500 characters")
        String description
) {
}
