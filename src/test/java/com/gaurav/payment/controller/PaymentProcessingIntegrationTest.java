package com.gaurav.payment.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.gaurav.payment.TestcontainersConfig;
import com.gaurav.payment.dto.common.PageResponse;
import com.gaurav.payment.dto.event.ConsumedPaymentEventResponse;
import com.gaurav.payment.dto.payment.CreatePaymentRequest;
import com.gaurav.payment.dto.payment.PaymentAttemptResponse;
import com.gaurav.payment.dto.payment.PaymentResponse;
import com.gaurav.payment.dto.payment.UpdatePaymentStatusRequest;
import com.gaurav.payment.entity.AttemptStatus;
import com.gaurav.payment.entity.PaymentEventType;
import com.gaurav.payment.entity.PaymentMethod;
import com.gaurav.payment.entity.PaymentStatus;
import com.gaurav.payment.repository.OutboxEventRepository;
import com.gaurav.payment.repository.PaymentRepository;
import com.gaurav.payment.support.DatabaseCleaner;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.ProblemDetail;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class PaymentProcessingIntegrationTest {

    @Autowired
    private RestTestClient restTestClient;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @BeforeEach
    void setUp() {
        databaseCleaner.clean();
    }

    @Test
    void fullPaymentLifecycleWithFailureRetryAndAuditTrail_shouldWorkEndToEnd() throws Exception {
        // 1. Create payment
        var createRequest = new CreatePaymentRequest(
                "ORD-E2E-100", "CUST-42", new BigDecimal("1250.50"), "INR", PaymentMethod.UPI
        );
        PaymentResponse created = restTestClient.post()
                .uri("/api/v1/payments")
                .header("Idempotency-Key", "e2e-key-100")
                .body(createRequest)
                .exchange()
                .expectStatus().isCreated()
                .expectBody(PaymentResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(created).isNotNull();
        assertThat(created.status()).isEqualTo(PaymentStatus.CREATED);
        String ref = created.paymentReference();

        // 2. Verify retrieval by ID, reference, and order
        PaymentResponse byId = restTestClient.get()
                .uri("/api/v1/payments/{id}", created.id())
                .exchange()
                .expectStatus().isOk()
                .expectBody(PaymentResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(byId).isNotNull();
        assertThat(byId.paymentReference()).isEqualTo(ref);

        PaymentResponse byRef = restTestClient.get()
                .uri("/api/v1/payments/reference/{ref}", ref)
                .exchange()
                .expectStatus().isOk()
                .expectBody(PaymentResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(byRef).isNotNull();
        assertThat(byRef.id()).isEqualTo(created.id());

        List<PaymentResponse> byOrder = restTestClient.get()
                .uri("/api/v1/payments/order/{order}", "ORD-E2E-100")
                .exchange()
                .expectStatus().isOk()
                .expectBody(new ParameterizedTypeReference<List<PaymentResponse>>() {})
                .returnResult()
                .getResponseBody();
        assertThat(byOrder).hasSize(1);

        // 3. CREATED -> PROCESSING -> FAILED
        PaymentResponse processing = restTestClient.patch()
                .uri("/api/v1/payments/reference/{ref}/status", ref)
                .body(new UpdatePaymentStatusRequest(PaymentStatus.PROCESSING, null))
                .exchange()
                .expectStatus().isOk()
                .expectBody(PaymentResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(processing.status()).isEqualTo(PaymentStatus.PROCESSING);

        PaymentResponse failed = restTestClient.patch()
                .uri("/api/v1/payments/reference/{ref}/status", ref)
                .body(new UpdatePaymentStatusRequest(PaymentStatus.FAILED, "Bank gateway timeout"))
                .exchange()
                .expectStatus().isOk()
                .expectBody(PaymentResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(failed.status()).isEqualTo(PaymentStatus.FAILED);
        assertThat(failed.failureReason()).isEqualTo("Bank gateway timeout");

        // 4. Ordinary PATCH transition from FAILED must be rejected (409)
        ProblemDetail blocked = restTestClient.patch()
                .uri("/api/v1/payments/reference/{ref}/status", ref)
                .body(new UpdatePaymentStatusRequest(PaymentStatus.PROCESSING, null))
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectBody(ProblemDetail.class)
                .returnResult()
                .getResponseBody();
        assertThat(blocked).isNotNull();
        assertThat(blocked.getProperties()).containsEntry("errorCode", "INVALID_PAYMENT_STATE_TRANSITION");

        // 5. Retry failed payment -> PROCESSING (attempt #2) -> SUCCESS
        PaymentResponse retried = restTestClient.post()
                .uri("/api/v1/payments/reference/{ref}/retry", ref)
                .exchange()
                .expectStatus().isOk()
                .expectBody(PaymentResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(retried.status()).isEqualTo(PaymentStatus.PROCESSING);
        assertThat(retried.attemptCount()).isEqualTo(2);

        PaymentResponse succeeded = restTestClient.patch()
                .uri("/api/v1/payments/reference/{ref}/status", ref)
                .body(new UpdatePaymentStatusRequest(PaymentStatus.SUCCESS, null))
                .exchange()
                .expectStatus().isOk()
                .expectBody(PaymentResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(succeeded.status()).isEqualTo(PaymentStatus.SUCCESS);

        // 6. Verify attempt history
        List<PaymentAttemptResponse> attempts = restTestClient.get()
                .uri("/api/v1/payments/reference/{ref}/attempts", ref)
                .exchange()
                .expectStatus().isOk()
                .expectBody(new ParameterizedTypeReference<List<PaymentAttemptResponse>>() {})
                .returnResult()
                .getResponseBody();
        assertThat(attempts).hasSize(2);
        assertThat(attempts.get(0).attemptNumber()).isEqualTo(1);
        assertThat(attempts.get(0).status()).isEqualTo(AttemptStatus.FAILED);
        assertThat(attempts.get(1).attemptNumber()).isEqualTo(2);
        assertThat(attempts.get(1).status()).isEqualTo(AttemptStatus.SUCCESS);

        // 7. Wait for Transactional Outbox -> Kafka -> Idempotent Consumer to audit all 5 events
        awaitCondition(Duration.ofSeconds(20), () -> {
            List<ConsumedPaymentEventResponse> audited = restTestClient.get()
                    .uri("/api/v1/payment-events/payment/{ref}", ref)
                    .exchange()
                    .expectStatus().isOk()
                    .expectBody(new ParameterizedTypeReference<List<ConsumedPaymentEventResponse>>() {})
                    .returnResult()
                    .getResponseBody();
            return audited != null && audited.size() == 5;
        });

        List<ConsumedPaymentEventResponse> events = restTestClient.get()
                .uri("/api/v1/payment-events/payment/{ref}", ref)
                .exchange()
                .expectStatus().isOk()
                .expectBody(new ParameterizedTypeReference<List<ConsumedPaymentEventResponse>>() {})
                .returnResult()
                .getResponseBody();
        assertThat(events).extracting(ConsumedPaymentEventResponse::eventType).containsExactly(
                PaymentEventType.PAYMENT_CREATED,
                PaymentEventType.PAYMENT_PROCESSING,
                PaymentEventType.PAYMENT_FAILED,
                PaymentEventType.PAYMENT_RETRIED,
                PaymentEventType.PAYMENT_SUCCEEDED
        );

        // 8. Query single event by eventId and paginated list
        String firstEventId = events.getFirst().eventId();
        ConsumedPaymentEventResponse singleEvent = restTestClient.get()
                .uri("/api/v1/payment-events/{eventId}", firstEventId)
                .exchange()
                .expectStatus().isOk()
                .expectBody(ConsumedPaymentEventResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(singleEvent).isNotNull();
        assertThat(singleEvent.paymentReference()).isEqualTo(ref);

        PageResponse<ConsumedPaymentEventResponse> page = restTestClient.get()
                .uri("/api/v1/payment-events?page=0&size=10")
                .exchange()
                .expectStatus().isOk()
                .expectBody(new ParameterizedTypeReference<PageResponse<ConsumedPaymentEventResponse>>() {})
                .returnResult()
                .getResponseBody();
        assertThat(page).isNotNull();
        assertThat(page.totalElements()).isEqualTo(5);
    }

    @Test
    void createPayment_underConcurrentDuplicateRequestsWithSameIdempotencyKey_shouldCreateExactlyOnce() throws Exception {
        int threads = 8;
        var request = new CreatePaymentRequest(
                "ORD-CONC-1", "CUST-99", new BigDecimal("750.00"), "USD", PaymentMethod.CARD
        );
        String key = "concurrent-idem-key-1";

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<PaymentResponse>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return restTestClient.post()
                        .uri("/api/v1/payments")
                        .header("Idempotency-Key", key)
                        .body(request)
                        .exchange()
                        .expectStatus().is2xxSuccessful()
                        .expectBody(PaymentResponse.class)
                        .returnResult()
                        .getResponseBody();
            }));
        }

        ready.await();
        start.countDown();

        List<PaymentResponse> responses = new ArrayList<>();
        for (Future<PaymentResponse> future : futures) {
            responses.add(future.get());
        }
        pool.shutdownNow();

        Set<String> uniqueReferences = responses.stream()
                .map(PaymentResponse::paymentReference)
                .collect(Collectors.toSet());
        assertThat(uniqueReferences).hasSize(1);
        assertThat(paymentRepository.count()).isEqualTo(1);
        assertThat(outboxEventRepository.count()).isEqualTo(1);

        // Reusing same key with different payload must return 409 Conflict
        var conflictingRequest = new CreatePaymentRequest(
                "ORD-CONC-1", "CUST-99", new BigDecimal("999.00"), "USD", PaymentMethod.CARD
        );
        restTestClient.post()
                .uri("/api/v1/payments")
                .header("Idempotency-Key", key)
                .body(conflictingRequest)
                .exchange()
                .expectStatus().isEqualTo(409);
    }

    @Test
    void actuatorHealthAndObservabilityEndpoints_shouldBeUp() {
        restTestClient.get()
                .uri("/actuator/health")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().exists("X-Request-Id");

        restTestClient.get()
                .uri("/actuator/health/liveness")
                .exchange()
                .expectStatus().isOk();

        restTestClient.get()
                .uri("/actuator/health/readiness")
                .exchange()
                .expectStatus().isOk();
    }

    private void awaitCondition(Duration timeout, BooleanSupplier condition) throws InterruptedException {
        Instant deadline = Instant.now().plus(timeout);
        while (Instant.now().isBefore(deadline)) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(150);
        }
        assertThat(condition.getAsBoolean()).as("Condition was not met within %s", timeout).isTrue();
    }
}
