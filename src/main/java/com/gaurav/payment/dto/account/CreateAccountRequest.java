package com.gaurav.payment.dto.account;

import com.gaurav.payment.entity.AccountType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record CreateAccountRequest(
        @NotBlank(message = "customerCode is required")
        @Size(max = 100, message = "customerCode must not exceed 100 characters")
        String customerCode,

        @NotNull(message = "accountType is required")
        AccountType accountType,

        @NotBlank(message = "currency is required")
        @Pattern(regexp = "^[A-Za-z]{3}$", message = "currency must be a 3-letter ISO-4217 code")
        String currency,

        @DecimalMin(value = "0.00", message = "initialBalance must be non-negative")
        @Digits(integer = 17, fraction = 2, message = "initialBalance must have at most 17 integer digits and 2 fractional digits")
        BigDecimal initialBalance
) {
}
