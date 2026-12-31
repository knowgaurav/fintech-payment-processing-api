package com.gaurav.payment.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.gaurav.payment.dto.payment.CreatePaymentRequest;
import com.gaurav.payment.entity.PaymentMethod;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class RequestHashServiceTest {

    private final RequestHashService requestHashService = new RequestHashService();

    @Test
    void hashCreatePaymentRequest_withEquivalentNormalizedInputs_shouldProduceIdenticalHash() {
        var req1 = new CreatePaymentRequest("ORD-1", "CUST-1", new BigDecimal("100"), "usd", PaymentMethod.CARD);
        var req2 = new CreatePaymentRequest(" ORD-1 ", "CUST-1", new BigDecimal("100.00"), "USD", PaymentMethod.CARD);

        String hash1 = requestHashService.hashCreatePaymentRequest(req1);
        String hash2 = requestHashService.hashCreatePaymentRequest(req2);

        assertThat(hash1).hasSize(64).isEqualTo(hash2);
    }

    @Test
    void hashCreatePaymentRequest_withDifferentAmount_shouldProduceDifferentHash() {
        var req1 = new CreatePaymentRequest("ORD-1", "CUST-1", new BigDecimal("100.00"), "USD", PaymentMethod.CARD);
        var req2 = new CreatePaymentRequest("ORD-1", "CUST-1", new BigDecimal("100.01"), "USD", PaymentMethod.CARD);

        assertThat(requestHashService.hashCreatePaymentRequest(req1))
                .isNotEqualTo(requestHashService.hashCreatePaymentRequest(req2));
    }
}
