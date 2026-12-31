package com.gaurav.payment.controller;

import com.gaurav.payment.dto.payment.CreatePaymentRequest;
import com.gaurav.payment.dto.payment.PaymentAttemptResponse;
import com.gaurav.payment.dto.payment.PaymentCreationResult;
import com.gaurav.payment.dto.payment.PaymentDetailResponse;
import com.gaurav.payment.dto.payment.PaymentResponse;
import com.gaurav.payment.dto.payment.UpdatePaymentStatusRequest;
import com.gaurav.payment.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/v1/payments")
@Tag(name = "Payments", description = "Payment creation, lifecycle management, attempt history, and retries")
public class PaymentController {

    public static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";
    public static final String IDEMPOTENCY_REPLAYED_HEADER = "Idempotency-Replayed";

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping
    @Operation(summary = "Create payment", description = "Creates a new payment idempotently when Idempotency-Key header is supplied.")
    public ResponseEntity<PaymentResponse> createPayment(
            @Valid @RequestBody CreatePaymentRequest request,
            @Parameter(description = "Optional client-generated idempotency key to prevent duplicate payments on retries")
            @RequestHeader(value = IDEMPOTENCY_KEY_HEADER, required = false) String idempotencyKey
    ) {
        PaymentCreationResult result = paymentService.createPayment(request, idempotencyKey);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(result.payment().id())
                .toUri();

        if (result.replayed()) {
            return ResponseEntity.ok()
                    .location(location)
                    .header(IDEMPOTENCY_REPLAYED_HEADER, "true")
                    .body(result.payment());
        }
        return ResponseEntity.created(location).body(result.payment());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get payment by ID")
    public ResponseEntity<PaymentResponse> getPaymentById(@PathVariable Long id) {
        return ResponseEntity.ok(paymentService.getPaymentById(id));
    }

    @GetMapping("/reference/{paymentReference}")
    @Operation(summary = "Get payment by payment reference")
    public ResponseEntity<PaymentResponse> getPaymentByReference(@PathVariable String paymentReference) {
        return ResponseEntity.ok(paymentService.getPaymentByReference(paymentReference));
    }

    @GetMapping("/reference/{paymentReference}/details")
    @Operation(
            summary = "Get joined payment details",
            description = "Returns payment joined with normalized customer, linked accounts, attempt history, and settlement/refund ledger transactions."
    )
    public ResponseEntity<PaymentDetailResponse> getPaymentDetails(@PathVariable String paymentReference) {
        return ResponseEntity.ok(paymentService.getPaymentDetails(paymentReference));
    }

    @GetMapping("/order/{orderReference}")
    @Operation(summary = "Get payments by order reference")
    public ResponseEntity<List<PaymentResponse>> getPaymentsByOrderReference(@PathVariable String orderReference) {
        return ResponseEntity.ok(paymentService.getPaymentsByOrderReference(orderReference));
    }

    @PatchMapping("/reference/{paymentReference}/status")
    @Operation(summary = "Update payment status", description = "Enforces strict payment lifecycle transitions.")
    public ResponseEntity<PaymentResponse> updatePaymentStatus(
            @PathVariable String paymentReference,
            @Valid @RequestBody UpdatePaymentStatusRequest request
    ) {
        return ResponseEntity.ok(paymentService.updatePaymentStatus(paymentReference, request));
    }

    @GetMapping("/reference/{paymentReference}/attempts")
    @Operation(summary = "Get payment attempt history")
    public ResponseEntity<List<PaymentAttemptResponse>> getPaymentAttempts(@PathVariable String paymentReference) {
        return ResponseEntity.ok(paymentService.getPaymentAttempts(paymentReference));
    }

    @PostMapping("/reference/{paymentReference}/retry")
    @Operation(summary = "Retry failed payment", description = "Transitions a FAILED payment back to PROCESSING and records a new attempt.")
    public ResponseEntity<PaymentResponse> retryFailedPayment(@PathVariable String paymentReference) {
        return ResponseEntity.ok(paymentService.retryFailedPayment(paymentReference));
    }
}
