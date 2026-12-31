package com.gaurav.payment.dto.customer;

import com.gaurav.payment.entity.KycStatus;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateCustomerRequest(
        @NotBlank(message = "customerCode is required")
        @Size(max = 100, message = "customerCode must not exceed 100 characters")
        String customerCode,

        @NotBlank(message = "fullName is required")
        @Size(max = 150, message = "fullName must not exceed 150 characters")
        String fullName,

        @NotBlank(message = "email is required")
        @Email(message = "email must be a valid email address")
        @Size(max = 255, message = "email must not exceed 255 characters")
        String email,

        KycStatus kycStatus
) {
}
