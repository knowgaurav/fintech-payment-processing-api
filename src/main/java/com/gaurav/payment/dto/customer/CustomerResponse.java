package com.gaurav.payment.dto.customer;

import com.gaurav.payment.dto.account.AccountResponse;
import com.gaurav.payment.entity.Customer;
import com.gaurav.payment.entity.KycStatus;
import java.time.Instant;
import java.util.List;

public record CustomerResponse(
        Long id,
        String customerCode,
        String fullName,
        String email,
        KycStatus kycStatus,
        List<AccountResponse> accounts,
        Instant createdAt,
        Instant updatedAt
) {
    public static CustomerResponse from(Customer customer, List<AccountResponse> accounts) {
        return new CustomerResponse(
                customer.getId(),
                customer.getCustomerCode(),
                customer.getFullName(),
                customer.getEmail(),
                customer.getKycStatus(),
                accounts,
                customer.getCreatedAt(),
                customer.getUpdatedAt()
        );
    }
}
