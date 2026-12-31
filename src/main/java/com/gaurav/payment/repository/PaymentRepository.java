package com.gaurav.payment.repository;

import com.gaurav.payment.entity.Payment;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    Optional<Payment> findByPaymentReference(String paymentReference);

    @Query("""
            SELECT p
            FROM Payment p
            LEFT JOIN FETCH p.customerEntity
            LEFT JOIN FETCH p.sourceAccount
            LEFT JOIN FETCH p.destinationAccount
            WHERE p.paymentReference = :paymentReference
            """)
    Optional<Payment> findDetailedByPaymentReference(@Param("paymentReference") String paymentReference);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Payment p WHERE p.paymentReference = :paymentReference")
    Optional<Payment> findByPaymentReferenceForUpdate(@Param("paymentReference") String paymentReference);

    Optional<Payment> findByIdempotencyKey(String idempotencyKey);

    List<Payment> findByOrderReferenceOrderByCreatedAtDescIdDesc(String orderReference);

    boolean existsByPaymentReference(String paymentReference);
}
