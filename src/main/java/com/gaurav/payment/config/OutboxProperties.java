package com.gaurav.payment.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "app.outbox")
public record OutboxProperties(
        boolean enabled,
        @Min(50) long pollIntervalMs,
        @Min(1) @Max(500) int batchSize,
        @Min(1) @Max(20) int maxRetries,
        @NotNull Duration leaseDuration,
        @NotNull Duration publishTimeout,
        @NotNull Duration initialBackoff,
        @NotNull Duration maxBackoff
) {
}
