package com.gaurav.payment.repository;

import com.gaurav.payment.entity.LedgerTransaction;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LedgerTransactionRepository extends JpaRepository<LedgerTransaction, Long> {

    Optional<LedgerTransaction> findByIdempotencyKey(String idempotencyKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM LedgerTransaction t WHERE t.transactionReference = :transactionReference")
    Optional<LedgerTransaction> findByTransactionReferenceForUpdate(
            @Param("transactionReference") String transactionReference
    );

    @Query("""
            SELECT DISTINCT t
            FROM LedgerTransaction t
            LEFT JOIN FETCH t.payment
            LEFT JOIN FETCH t.sourceAccount
            LEFT JOIN FETCH t.destinationAccount
            LEFT JOIN FETCH t.entries e
            LEFT JOIN FETCH e.account ea
            LEFT JOIN FETCH ea.customer
            WHERE t.transactionReference = :transactionReference
            """)
    Optional<LedgerTransaction> findDetailedByTransactionReference(
            @Param("transactionReference") String transactionReference
    );

    @Query("""
            SELECT DISTINCT t
            FROM LedgerTransaction t
            LEFT JOIN FETCH t.payment
            LEFT JOIN FETCH t.sourceAccount
            LEFT JOIN FETCH t.destinationAccount
            LEFT JOIN FETCH t.entries e
            LEFT JOIN FETCH e.account ea
            LEFT JOIN FETCH ea.customer
            WHERE t.idempotencyKey = :idempotencyKey
            """)
    Optional<LedgerTransaction> findDetailedByIdempotencyKey(@Param("idempotencyKey") String idempotencyKey);

    @Query("""
            SELECT DISTINCT t
            FROM LedgerTransaction t
            LEFT JOIN FETCH t.payment p
            LEFT JOIN FETCH t.sourceAccount
            LEFT JOIN FETCH t.destinationAccount
            LEFT JOIN FETCH t.entries e
            LEFT JOIN FETCH e.account ea
            LEFT JOIN FETCH ea.customer
            WHERE p.paymentReference = :paymentReference
            ORDER BY t.createdAt ASC, t.id ASC
            """)
    List<LedgerTransaction> findDetailedByPaymentReference(@Param("paymentReference") String paymentReference);
}
