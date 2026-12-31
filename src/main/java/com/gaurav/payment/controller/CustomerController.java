package com.gaurav.payment.controller;

import com.gaurav.payment.dto.customer.CreateCustomerRequest;
import com.gaurav.payment.dto.customer.CustomerFinancialSummaryResponse;
import com.gaurav.payment.dto.customer.CustomerResponse;
import com.gaurav.payment.service.CustomerAccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/v1/customers")
@Tag(name = "Customers", description = "Normalized customer records and aggregated multi-table financial summaries")
public class CustomerController {

    private final CustomerAccountService customerAccountService;

    public CustomerController(CustomerAccountService customerAccountService) {
        this.customerAccountService = customerAccountService;
    }

    @PostMapping
    @Operation(summary = "Create customer")
    public ResponseEntity<CustomerResponse> createCustomer(@Valid @RequestBody CreateCustomerRequest request) {
        CustomerResponse created = customerAccountService.createCustomer(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{customerCode}")
                .buildAndExpand(created.customerCode())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping("/{customerCode}")
    @Operation(summary = "Get customer with linked accounts")
    public ResponseEntity<CustomerResponse> getCustomer(@PathVariable String customerCode) {
        return ResponseEntity.ok(customerAccountService.getCustomer(customerCode));
    }

    @GetMapping("/{customerCode}/summary")
    @Operation(
            summary = "Get customer financial summary",
            description = "Aggregates balances per currency and settled payment volume using multi-table MySQL JOIN + GROUP BY queries."
    )
    public ResponseEntity<CustomerFinancialSummaryResponse> getCustomerFinancialSummary(
            @PathVariable String customerCode
    ) {
        return ResponseEntity.ok(customerAccountService.getCustomerFinancialSummary(customerCode));
    }
}
