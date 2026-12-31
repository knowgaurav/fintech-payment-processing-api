package com.gaurav.payment.entity;

public enum PaymentEventType {
    PAYMENT_CREATED,
    PAYMENT_PROCESSING,
    PAYMENT_SUCCEEDED,
    PAYMENT_FAILED,
    PAYMENT_CANCELLED,
    PAYMENT_RETRIED
}
