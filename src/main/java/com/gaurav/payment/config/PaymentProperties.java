package com.gaurav.payment.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "app.payment")
public record PaymentProperties(
        @Min(1) @Max(20) int maxAttempts
) {
    public PaymentProperties {
        if (maxAttempts == 0) {
            maxAttempts = 5;
        }
    }
}
