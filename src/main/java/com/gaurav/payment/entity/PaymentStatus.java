package com.gaurav.payment.entity;

public enum PaymentStatus {
    CREATED(AttemptStatus.INITIATED, PaymentEventType.PAYMENT_CREATED),
    PROCESSING(AttemptStatus.PROCESSING, PaymentEventType.PAYMENT_PROCESSING),
    SUCCESS(AttemptStatus.SUCCESS, PaymentEventType.PAYMENT_SUCCEEDED),
    FAILED(AttemptStatus.FAILED, PaymentEventType.PAYMENT_FAILED),
    CANCELLED(AttemptStatus.CANCELLED, PaymentEventType.PAYMENT_CANCELLED);

    private final AttemptStatus attemptStatus;
    private final PaymentEventType eventType;

    PaymentStatus(AttemptStatus attemptStatus, PaymentEventType eventType) {
        this.attemptStatus = attemptStatus;
        this.eventType = eventType;
    }

    public AttemptStatus toAttemptStatus() {
        return attemptStatus;
    }

    public PaymentEventType toEventType() {
        return eventType;
    }
}
