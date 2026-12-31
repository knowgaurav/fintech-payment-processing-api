package com.gaurav.payment.controller;

import com.gaurav.payment.dto.account.AccountResponse;
import com.gaurav.payment.dto.account.AccountStatementEntryResponse;
import com.gaurav.payment.dto.account.CreateAccountRequest;
import com.gaurav.payment.dto.account.UpdateAccountStatusRequest;
import com.gaurav.payment.dto.common.PageResponse;
import com.gaurav.payment.service.CustomerAccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/v1/accounts")
@Tag(name = "Accounts", description = "Multi-currency financial accounts and joined ledger statements")
public class AccountController {

    private final CustomerAccountService customerAccountService;

    public AccountController(CustomerAccountService customerAccountService) {
        this.customerAccountService = customerAccountService;
    }

    @PostMapping
    @Operation(summary = "Open account for a customer")
    public ResponseEntity<AccountResponse> createAccount(@Valid @RequestBody CreateAccountRequest request) {
        AccountResponse created = customerAccountService.createAccount(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{accountNumber}")
                .buildAndExpand(created.accountNumber())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping("/{accountNumber}")
    @Operation(summary = "Get account details joined with customer")
    public ResponseEntity<AccountResponse> getAccount(@PathVariable String accountNumber) {
        return ResponseEntity.ok(customerAccountService.getAccount(accountNumber));
    }

    @GetMapping("/{accountNumber}/statement")
    @Operation(
            summary = "Get paginated account statement",
            description = "Executes a multi-table INNER/LEFT JOIN projection across ledger_entries, ledger_transactions, accounts, and payments."
    )
    public ResponseEntity<PageResponse<AccountStatementEntryResponse>> getAccountStatement(
            @PathVariable String accountNumber,
            Pageable pageable
    ) {
        return ResponseEntity.ok(customerAccountService.getAccountStatement(accountNumber, pageable));
    }

    @PatchMapping("/{accountNumber}/status")
    @Operation(summary = "Update account status (ACTIVE, FROZEN, CLOSED)")
    public ResponseEntity<AccountResponse> updateAccountStatus(
            @PathVariable String accountNumber,
            @Valid @RequestBody UpdateAccountStatusRequest request
    ) {
        return ResponseEntity.ok(customerAccountService.updateAccountStatus(accountNumber, request));
    }
}
