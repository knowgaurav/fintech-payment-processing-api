package com.gaurav.payment.dto.payment;

import com.gaurav.payment.entity.PaymentMethod;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record CreatePaymentRequest(
        @NotBlank(message = "orderReference is required")
        @Size(max = 100, message = "orderReference must not exceed 100 characters")
        String orderReference,

        @NotBlank(message = "customerId is required")
        @Size(max = 100, message = "customerId must not exceed 100 characters")
        String customerId,

        @NotNull(message = "amount is required")
        @DecimalMin(value = "0.01", message = "amount must be greater than or equal to 0.01")
        @Digits(integer = 17, fraction = 2, message = "amount must have at most 17 integer digits and 2 fractional digits")
        BigDecimal amount,

        @NotBlank(message = "currency is required")
        @Pattern(regexp = "^[A-Za-z]{3}$", message = "currency must be a 3-letter ISO-4217 code")
        String currency,

        @NotNull(message = "paymentMethod is required")
        PaymentMethod paymentMethod
) {
}
