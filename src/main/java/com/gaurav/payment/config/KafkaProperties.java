package com.gaurav.payment.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "app.kafka")
public record KafkaProperties(
        @NotNull @Valid Topics topics,
        @NotNull @Valid Consumer consumer
) {
    public record Topics(
            @NotBlank String paymentEvents,
            @NotBlank String paymentEventsDlt
    ) {
    }

    public record Consumer(
            @NotNull @Valid Retry retry
    ) {
    }

    public record Retry(
            @Min(0) int maxAttempts,
            @Min(50) long initialIntervalMs,
            @DecimalMin("1.0") double multiplier,
            @Min(50) long maxIntervalMs
    ) {
    }
}
