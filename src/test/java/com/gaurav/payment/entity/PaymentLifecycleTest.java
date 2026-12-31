package com.gaurav.payment.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gaurav.payment.exception.ConflictException;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class PaymentLifecycleTest {

    @Test
    void create_withValidInputs_shouldInitializeCreatedPaymentWithAttemptOne() {
        Payment payment = Payment.create(
                "PAY-001", "ORD-100", "CUST-1", new BigDecimal("199.9"), "usd",
                PaymentMethod.CARD, "idem-1", "hash-1"
        );

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.CREATED);
        assertThat(payment.getAttemptCount()).isEqualTo(1);
        assertThat(payment.getAmount()).isEqualByComparingTo("199.90");
        assertThat(payment.getCurrency()).isEqualTo("USD");
    }

    @Test
    void create_withNonPositiveAmount_shouldThrowIllegalArgumentException() {
        assertThatThrownBy(() -> Payment.create(
                "PAY-001", "ORD-100", "CUST-1", BigDecimal.ZERO, "USD",
                PaymentMethod.CARD, null, "hash-1"
        )).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void transitionTo_createdToProcessingToSuccess_shouldSucceed() {
        Payment payment = newPayment();

        PaymentEventType processingEvent = payment.transitionTo(PaymentStatus.PROCESSING, null);
        assertThat(processingEvent).isEqualTo(PaymentEventType.PAYMENT_PROCESSING);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PROCESSING);

        PaymentEventType successEvent = payment.transitionTo(PaymentStatus.SUCCESS, null);
        assertThat(successEvent).isEqualTo(PaymentEventType.PAYMENT_SUCCEEDED);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(payment.getFailureReason()).isNull();
    }

    @Test
    void transitionTo_createdToCancelled_shouldSucceedAndBeTerminal() {
        Payment payment = newPayment();

        PaymentEventType cancelEvent = payment.transitionTo(PaymentStatus.CANCELLED, null);
        assertThat(cancelEvent).isEqualTo(PaymentEventType.PAYMENT_CANCELLED);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.CANCELLED);

        assertThatThrownBy(() -> payment.transitionTo(PaymentStatus.PROCESSING, null))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("terminal status CANCELLED");
    }

    @Test
    void transitionTo_fromSuccessOrCreatedToSuccessDirectly_shouldThrowConflict() {
        Payment createdPayment = newPayment();
        assertThatThrownBy(() -> createdPayment.transitionTo(PaymentStatus.SUCCESS, null))
                .isInstanceOf(ConflictException.class)
                .extracting("errorCode")
                .isEqualTo("INVALID_PAYMENT_STATE_TRANSITION");

        createdPayment.transitionTo(PaymentStatus.PROCESSING, null);
        createdPayment.transitionTo(PaymentStatus.SUCCESS, null);

        assertThatThrownBy(() -> createdPayment.transitionTo(PaymentStatus.FAILED, "late failure"))
                .isInstanceOf(ConflictException.class)
                .extracting("errorCode")
                .isEqualTo("INVALID_PAYMENT_STATE_TRANSITION");
    }

    @Test
    void transitionTo_fromFailedViaPatch_shouldBeBlockedAndRequireRetryEndpoint() {
        Payment payment = newPayment();
        payment.transitionTo(PaymentStatus.PROCESSING, null);
        payment.transitionTo(PaymentStatus.FAILED, "Insufficient funds");

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(payment.getFailureReason()).isEqualTo("Insufficient funds");

        assertThatThrownBy(() -> payment.transitionTo(PaymentStatus.PROCESSING, null))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("retry endpoint");
    }

    @Test
    void startRetry_whenFailedAndUnderLimit_shouldIncrementAttemptAndMoveToProcessing() {
        Payment payment = newPayment();
        payment.transitionTo(PaymentStatus.PROCESSING, null);
        payment.transitionTo(PaymentStatus.FAILED, "Timeout");

        payment.startRetry(3);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PROCESSING);
        assertThat(payment.getAttemptCount()).isEqualTo(2);
        assertThat(payment.getFailureReason()).isNull();
    }

    @Test
    void startRetry_whenNotFailedOrAtMaxAttempts_shouldThrowConflict() {
        Payment createdPayment = newPayment();
        assertThatThrownBy(() -> createdPayment.startRetry(3))
                .isInstanceOf(ConflictException.class)
                .extracting("errorCode")
                .isEqualTo("PAYMENT_RETRY_NOT_ALLOWED");

        createdPayment.transitionTo(PaymentStatus.PROCESSING, null);
        createdPayment.transitionTo(PaymentStatus.FAILED, "Timeout");
        createdPayment.startRetry(2);
        createdPayment.transitionTo(PaymentStatus.FAILED, "Timeout again");

        assertThatThrownBy(() -> createdPayment.startRetry(2))
                .isInstanceOf(ConflictException.class)
                .extracting("errorCode")
                .isEqualTo("PAYMENT_RETRY_LIMIT_EXCEEDED");
    }

    private Payment newPayment() {
        return Payment.create(
                "PAY-TEST-001", "ORD-1", "CUST-1", new BigDecimal("250.00"),
                "USD", PaymentMethod.CARD, "key-1", "hash-1"
        );
    }
}
