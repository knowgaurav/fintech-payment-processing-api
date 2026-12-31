package com.gaurav.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.gaurav.payment.config.PaymentProperties;
import com.gaurav.payment.dto.payment.CreatePaymentRequest;
import com.gaurav.payment.dto.payment.PaymentCreationResult;
import com.gaurav.payment.dto.payment.PaymentResponse;
import com.gaurav.payment.dto.payment.UpdatePaymentStatusRequest;
import com.gaurav.payment.entity.AttemptStatus;
import com.gaurav.payment.entity.Payment;
import com.gaurav.payment.entity.PaymentAttempt;
import com.gaurav.payment.entity.PaymentEventType;
import com.gaurav.payment.entity.PaymentMethod;
import com.gaurav.payment.entity.PaymentStatus;
import com.gaurav.payment.exception.BadRequestException;
import com.gaurav.payment.exception.ConflictException;
import com.gaurav.payment.exception.ResourceNotFoundException;
import com.gaurav.payment.observability.PaymentMetrics;
import com.gaurav.payment.repository.CustomerRepository;
import com.gaurav.payment.repository.LedgerTransactionRepository;
import com.gaurav.payment.repository.PaymentAttemptRepository;
import com.gaurav.payment.repository.PaymentRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private PaymentAttemptRepository paymentAttemptRepository;
    @Mock
    private CustomerRepository customerRepository;
    @Mock
    private LedgerTransactionRepository ledgerTransactionRepository;
    @Mock
    private OutboxEventWriter outboxEventWriter;
    @Mock
    private TransactionTemplate transactionTemplate;

    private RequestHashService requestHashService;
    private PaymentMetrics paymentMetrics;
    private PaymentService paymentService;

    @BeforeEach
    void setUp() {
        requestHashService = new RequestHashService();
        paymentMetrics = new PaymentMetrics(new SimpleMeterRegistry());
        paymentService = new PaymentService(
                paymentRepository,
                paymentAttemptRepository,
                customerRepository,
                ledgerTransactionRepository,
                outboxEventWriter,
                requestHashService,
                transactionTemplate,
                new PaymentProperties(5),
                paymentMetrics
        );
    }

    @Test
    void createPayment_whenNew_shouldPersistPaymentAttemptAndOutboxEvent() {
        var request = new CreatePaymentRequest("ORD-10", "CUST-1", new BigDecimal("500.00"), "INR", PaymentMethod.UPI);
        when(paymentRepository.findByIdempotencyKey("idem-10")).thenReturn(Optional.empty());
        when(transactionTemplate.execute(any())).thenAnswer(inv -> {
            TransactionCallback<?> cb = inv.getArgument(0);
            return cb.doInTransaction(null);
        });
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        PaymentCreationResult result = paymentService.createPayment(request, "idem-10");

        assertThat(result.replayed()).isFalse();
        assertThat(result.payment().status()).isEqualTo(PaymentStatus.CREATED);
        assertThat(result.payment().attemptCount()).isEqualTo(1);
        verify(paymentAttemptRepository).save(any(PaymentAttempt.class));
        verify(outboxEventWriter).recordPaymentEvent(any(Payment.class), eq(PaymentEventType.PAYMENT_CREATED));
    }

    @Test
    void createPayment_whenIdempotencyKeyReusedWithSamePayload_shouldReplayWithoutCreatingDuplicate() {
        var request = new CreatePaymentRequest("ORD-10", "CUST-1", new BigDecimal("500.00"), "INR", PaymentMethod.UPI);
        String hash = requestHashService.hashCreatePaymentRequest(request);
        Payment existing = Payment.create(
                "PAY-EXISTING", "ORD-10", "CUST-1", new BigDecimal("500.00"), "INR", PaymentMethod.UPI, "idem-10", hash
        );
        when(paymentRepository.findByIdempotencyKey("idem-10")).thenReturn(Optional.of(existing));

        PaymentCreationResult result = paymentService.createPayment(request, "idem-10");

        assertThat(result.replayed()).isTrue();
        assertThat(result.payment().paymentReference()).isEqualTo("PAY-EXISTING");
        verify(paymentRepository, never()).saveAndFlush(any());
        verify(outboxEventWriter, never()).recordPaymentEvent(any(), any());
    }

    @Test
    void createPayment_whenIdempotencyKeyReusedWithDifferentPayload_shouldThrowConflict() {
        var original = new CreatePaymentRequest("ORD-10", "CUST-1", new BigDecimal("500.00"), "INR", PaymentMethod.UPI);
        var different = new CreatePaymentRequest("ORD-10", "CUST-1", new BigDecimal("999.00"), "INR", PaymentMethod.UPI);
        Payment existing = Payment.create(
                "PAY-EXISTING", "ORD-10", "CUST-1", new BigDecimal("500.00"), "INR",
                PaymentMethod.UPI, "idem-10", requestHashService.hashCreatePaymentRequest(original)
        );
        when(paymentRepository.findByIdempotencyKey("idem-10")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> paymentService.createPayment(different, "idem-10"))
                .isInstanceOf(ConflictException.class)
                .extracting("errorCode")
                .isEqualTo("IDEMPOTENCY_KEY_CONFLICT");
    }

    @Test
    void createPayment_whenIdempotencyKeyBlank_shouldThrowBadRequest() {
        var request = new CreatePaymentRequest("ORD-10", "CUST-1", new BigDecimal("500.00"), "INR", PaymentMethod.UPI);

        assertThatThrownBy(() -> paymentService.createPayment(request, "   "))
                .isInstanceOf(BadRequestException.class)
                .extracting("errorCode")
                .isEqualTo("INVALID_IDEMPOTENCY_KEY");
    }

    @Test
    void updatePaymentStatus_whenValidTransition_shouldUpdateAttemptAndWriteOutbox() {
        Payment payment = Payment.create(
                "PAY-1", "ORD-1", "CUST-1", new BigDecimal("100.00"), "USD", PaymentMethod.CARD, null, "h1"
        );
        PaymentAttempt attempt = PaymentAttempt.create(payment, 1, AttemptStatus.INITIATED);
        when(paymentRepository.findByPaymentReferenceForUpdate("PAY-1")).thenReturn(Optional.of(payment));
        when(paymentRepository.saveAndFlush(payment)).thenReturn(payment);
        when(paymentAttemptRepository.findTopByPaymentIdOrderByAttemptNumberDesc(any())).thenReturn(Optional.of(attempt));

        PaymentResponse updated = paymentService.updatePaymentStatus(
                "PAY-1",
                new UpdatePaymentStatusRequest(PaymentStatus.PROCESSING, null)
        );

        assertThat(updated.status()).isEqualTo(PaymentStatus.PROCESSING);
        assertThat(attempt.getStatus()).isEqualTo(AttemptStatus.PROCESSING);
        verify(outboxEventWriter).recordPaymentEvent(payment, PaymentEventType.PAYMENT_PROCESSING);
    }

    @Test
    void retryFailedPayment_whenFailed_shouldCreateNewAttemptAndRecordRetryOutboxEvent() {
        Payment payment = Payment.create(
                "PAY-1", "ORD-1", "CUST-1", new BigDecimal("100.00"), "USD", PaymentMethod.CARD, null, "h1"
        );
        payment.transitionTo(PaymentStatus.PROCESSING, null);
        payment.transitionTo(PaymentStatus.FAILED, "Gateway timeout");
        when(paymentRepository.findByPaymentReferenceForUpdate("PAY-1")).thenReturn(Optional.of(payment));
        when(paymentRepository.saveAndFlush(payment)).thenReturn(payment);

        PaymentResponse retried = paymentService.retryFailedPayment("PAY-1");

        assertThat(retried.status()).isEqualTo(PaymentStatus.PROCESSING);
        assertThat(retried.attemptCount()).isEqualTo(2);
        verify(paymentAttemptRepository).save(any(PaymentAttempt.class));
        verify(outboxEventWriter).recordPaymentEvent(payment, PaymentEventType.PAYMENT_RETRIED);
    }

    @Test
    void getPaymentById_whenMissing_shouldThrowNotFound() {
        when(paymentRepository.findById(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> paymentService.getPaymentById(404L))
                .isInstanceOf(ResourceNotFoundException.class)
                .extracting("errorCode")
                .isEqualTo("PAYMENT_NOT_FOUND");
    }
}
