package com.gaurav.payment.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gaurav.payment.dto.payment.CreatePaymentRequest;
import com.gaurav.payment.dto.payment.PaymentAttemptResponse;
import com.gaurav.payment.dto.payment.PaymentCreationResult;
import com.gaurav.payment.dto.payment.PaymentResponse;
import com.gaurav.payment.dto.payment.UpdatePaymentStatusRequest;
import com.gaurav.payment.entity.AttemptStatus;
import com.gaurav.payment.entity.PaymentMethod;
import com.gaurav.payment.entity.PaymentStatus;
import com.gaurav.payment.exception.ConflictException;
import com.gaurav.payment.exception.GlobalExceptionHandler;
import com.gaurav.payment.exception.ResourceNotFoundException;
import com.gaurav.payment.observability.RequestCorrelationFilter;
import com.gaurav.payment.service.PaymentService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest(PaymentController.class)
@Import({GlobalExceptionHandler.class, RequestCorrelationFilter.class})
class PaymentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JsonMapper jsonMapper;

    @MockitoBean
    private PaymentService paymentService;

    @Test
    void createPayment_withValidRequest_shouldReturn201AndLocationHeader() throws Exception {
        var request = new CreatePaymentRequest("ORD-1", "CUST-1", new BigDecimal("250.00"), "USD", PaymentMethod.CARD);
        var response = samplePayment(1L, "PAY-1", PaymentStatus.CREATED, 1);
        when(paymentService.createPayment(any(), eq("idem-1")))
                .thenReturn(new PaymentCreationResult(response, false));

        mockMvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", "idem-1")
                        .header("X-Request-Id", "req-trace-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/v1/payments/1"))
                .andExpect(header().string("X-Request-Id", "req-trace-123"))
                .andExpect(jsonPath("$.paymentReference").value("PAY-1"))
                .andExpect(jsonPath("$.status").value("CREATED"));
    }

    @Test
    void createPayment_whenIdempotentReplay_shouldReturn200WithReplayedHeader() throws Exception {
        var request = new CreatePaymentRequest("ORD-1", "CUST-1", new BigDecimal("250.00"), "USD", PaymentMethod.CARD);
        var response = samplePayment(1L, "PAY-1", PaymentStatus.CREATED, 1);
        when(paymentService.createPayment(any(), eq("idem-1")))
                .thenReturn(new PaymentCreationResult(response, true));

        mockMvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", "idem-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotency-Replayed", "true"))
                .andExpect(jsonPath("$.paymentReference").value("PAY-1"));
    }

    @Test
    void createPayment_withInvalidPayload_shouldReturn400ProblemDetailWithViolations() throws Exception {
        mockMvc.perform(post("/api/v1/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderReference\":\"\",\"amount\":-10,\"currency\":\"US\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.violations").isArray());
    }

    @Test
    void getPaymentById_whenNotFound_shouldReturn404ProblemDetail() throws Exception {
        when(paymentService.getPaymentById(999L))
                .thenThrow(new ResourceNotFoundException("PAYMENT_NOT_FOUND", "Payment with id 999 not found"));

        mockMvc.perform(get("/api/v1/payments/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("PAYMENT_NOT_FOUND"))
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void updatePaymentStatus_whenInvalidTransition_shouldReturn409ProblemDetail() throws Exception {
        when(paymentService.updatePaymentStatus(eq("PAY-1"), any()))
                .thenThrow(new ConflictException("INVALID_PAYMENT_STATE_TRANSITION", "Cannot transition"));

        mockMvc.perform(patch("/api/v1/payments/reference/PAY-1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(new UpdatePaymentStatusRequest(PaymentStatus.SUCCESS, null))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("INVALID_PAYMENT_STATE_TRANSITION"))
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void getAttemptsAndRetry_shouldReturnExpectedPayloads() throws Exception {
        when(paymentService.getPaymentAttempts("PAY-1")).thenReturn(List.of(
                new PaymentAttemptResponse(1L, "PAY-1", 1, AttemptStatus.FAILED, "Declined", Instant.now(), Instant.now())
        ));
        when(paymentService.retryFailedPayment("PAY-1"))
                .thenReturn(samplePayment(1L, "PAY-1", PaymentStatus.PROCESSING, 2));

        mockMvc.perform(get("/api/v1/payments/reference/PAY-1/attempts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].attemptNumber").value(1))
                .andExpect(jsonPath("$[0].status").value("FAILED"));

        mockMvc.perform(post("/api/v1/payments/reference/PAY-1/retry"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROCESSING"))
                .andExpect(jsonPath("$.attemptCount").value(2));
    }

    private PaymentResponse samplePayment(Long id, String ref, PaymentStatus status, int attempts) {
        return new PaymentResponse(
                id, ref, "ORD-1", "CUST-1", new BigDecimal("250.00"), "USD",
                PaymentMethod.CARD, status, null, attempts, Instant.now(), Instant.now()
        );
    }
}
