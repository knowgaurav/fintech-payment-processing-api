package com.gaurav.payment.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gaurav.payment.dto.common.PageResponse;
import com.gaurav.payment.dto.event.ConsumedPaymentEventResponse;
import com.gaurav.payment.entity.PaymentEventType;
import com.gaurav.payment.entity.PaymentStatus;
import com.gaurav.payment.exception.GlobalExceptionHandler;
import com.gaurav.payment.exception.ResourceNotFoundException;
import com.gaurav.payment.service.ConsumedPaymentEventService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(PaymentEventAuditController.class)
@Import(GlobalExceptionHandler.class)
class PaymentEventAuditControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ConsumedPaymentEventService consumedPaymentEventService;

    @Test
    void getAllEvents_shouldReturnPaginatedResponse() throws Exception {
        var event = sampleEvent("evt-1", "PAY-1");
        when(consumedPaymentEventService.getAllEvents(any()))
                .thenReturn(new PageResponse<>(List.of(event), 0, 20, 1, 1, true));

        mockMvc.perform(get("/api/v1/payment-events?page=0&size=20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].eventId").value("evt-1"))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void getEventById_whenMissing_shouldReturn404ProblemDetail() throws Exception {
        when(consumedPaymentEventService.getEventByEventId("missing"))
                .thenThrow(new ResourceNotFoundException("PAYMENT_EVENT_NOT_FOUND", "Not found"));

        mockMvc.perform(get("/api/v1/payment-events/missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("PAYMENT_EVENT_NOT_FOUND"));
    }

    @Test
    void getEventsForPayment_shouldReturnOrderedList() throws Exception {
        when(consumedPaymentEventService.getEventsByPaymentReference("PAY-1"))
                .thenReturn(List.of(sampleEvent("evt-1", "PAY-1")));

        mockMvc.perform(get("/api/v1/payment-events/payment/PAY-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].paymentReference").value("PAY-1"));
    }

    private ConsumedPaymentEventResponse sampleEvent(String eventId, String paymentRef) {
        return new ConsumedPaymentEventResponse(
                1L, eventId, PaymentEventType.PAYMENT_CREATED, paymentRef, "ORD-1",
                PaymentStatus.CREATED, new BigDecimal("100.00"), "USD", 1, 1,
                "payment-events", 0, 0L, Instant.now(), Instant.now()
        );
    }
}
