package com.gaurav.payment.dto.payment;

import com.gaurav.payment.entity.AttemptStatus;
import com.gaurav.payment.entity.PaymentAttempt;
import java.time.Instant;

public record PaymentAttemptResponse(
        Long id,
        String paymentReference,
        int attemptNumber,
        AttemptStatus status,
        String failureReason,
        Instant createdAt,
        Instant updatedAt
) {
    public static PaymentAttemptResponse from(PaymentAttempt attempt) {
        return new PaymentAttemptResponse(
                attempt.getId(),
                attempt.getPaymentReference(),
                attempt.getAttemptNumber(),
                attempt.getStatus(),
                attempt.getFailureReason(),
                attempt.getCreatedAt(),
                attempt.getUpdatedAt()
        );
    }
}
