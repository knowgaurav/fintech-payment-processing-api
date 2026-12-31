package com.gaurav.payment.repository;

import com.gaurav.payment.dto.customer.CurrencyBalanceSummary;
import com.gaurav.payment.dto.customer.CustomerPaymentSummary;
import com.gaurav.payment.entity.Customer;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CustomerRepository extends JpaRepository<Customer, Long> {

    Optional<Customer> findByCustomerCode(String customerCode);

    boolean existsByCustomerCode(String customerCode);

    boolean existsByEmail(String email);

    @Query("""
            SELECT new com.gaurav.payment.dto.customer.CurrencyBalanceSummary(
                a.currency,
                COUNT(a.id),
                COALESCE(SUM(a.balance), 0)
            )
            FROM Customer c
            INNER JOIN Account a ON a.customer = c
            WHERE c.customerCode = :customerCode
            GROUP BY a.currency
            ORDER BY a.currency ASC
            """)
    List<CurrencyBalanceSummary> findCurrencyBalancesByCustomerCode(@Param("customerCode") String customerCode);

    @Query("""
            SELECT new com.gaurav.payment.dto.customer.CustomerPaymentSummary(
                COUNT(p.id),
                COALESCE(SUM(CASE WHEN p.status = com.gaurav.payment.entity.PaymentStatus.SUCCESS THEN 1L ELSE 0L END), 0L),
                COALESCE(SUM(CASE WHEN p.status = com.gaurav.payment.entity.PaymentStatus.SUCCESS THEN p.amount ELSE 0 END), 0)
            )
            FROM Customer c
            LEFT JOIN Payment p ON p.customerEntity = c OR p.customerId = c.customerCode
            WHERE c.customerCode = :customerCode
            GROUP BY c.id
            """)
    Optional<CustomerPaymentSummary> findPaymentSummaryByCustomerCode(@Param("customerCode") String customerCode);
}
