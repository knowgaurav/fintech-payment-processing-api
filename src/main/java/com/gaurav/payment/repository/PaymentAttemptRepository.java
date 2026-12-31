package com.gaurav.payment.repository;

import com.gaurav.payment.entity.PaymentAttempt;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentAttemptRepository extends JpaRepository<PaymentAttempt, Long> {

    List<PaymentAttempt> findByPaymentReferenceOrderByAttemptNumberAsc(String paymentReference);

    Optional<PaymentAttempt> findTopByPaymentIdOrderByAttemptNumberDesc(Long paymentId);
}
