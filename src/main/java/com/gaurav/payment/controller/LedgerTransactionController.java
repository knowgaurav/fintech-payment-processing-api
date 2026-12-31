package com.gaurav.payment.controller;

import com.gaurav.payment.dto.transaction.DepositWithdrawRequest;
import com.gaurav.payment.dto.transaction.LedgerTransactionResponse;
import com.gaurav.payment.dto.transaction.SettlePaymentRequest;
import com.gaurav.payment.dto.transaction.TransactionResult;
import com.gaurav.payment.dto.transaction.TransferRequest;
import com.gaurav.payment.service.LedgerTransactionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/v1/transactions")
@Tag(name = "Ledger Transactions", description = "ACID double-entry MySQL transactions: deposits, withdrawals, deadlock-free transfers, payment settlements, and reversals")
public class LedgerTransactionController {

    private final LedgerTransactionService ledgerTransactionService;

    public LedgerTransactionController(LedgerTransactionService ledgerTransactionService) {
        this.ledgerTransactionService = ledgerTransactionService;
    }

    @PostMapping("/deposit")
    @Operation(summary = "Deposit funds into an account")
    public ResponseEntity<LedgerTransactionResponse> deposit(
            @Valid @RequestBody DepositWithdrawRequest request,
            @RequestHeader(value = PaymentController.IDEMPOTENCY_KEY_HEADER, required = false) String idempotencyKey
    ) {
        return toResponse(ledgerTransactionService.deposit(request, idempotencyKey));
    }

    @PostMapping("/withdraw")
    @Operation(summary = "Withdraw funds from an account")
    public ResponseEntity<LedgerTransactionResponse> withdraw(
            @Valid @RequestBody DepositWithdrawRequest request,
            @RequestHeader(value = PaymentController.IDEMPOTENCY_KEY_HEADER, required = false) String idempotencyKey
    ) {
        return toResponse(ledgerTransactionService.withdraw(request, idempotencyKey));
    }

    @PostMapping("/transfer")
    @Operation(
            summary = "Transfer funds between two accounts",
            description = "Executes a deadlock-free ACID double-entry transfer using deterministic ascending-ID MySQL row locking."
    )
    public ResponseEntity<LedgerTransactionResponse> transfer(
            @Valid @RequestBody TransferRequest request,
            @RequestHeader(value = PaymentController.IDEMPOTENCY_KEY_HEADER, required = false) String idempotencyKey
    ) {
        return toResponse(ledgerTransactionService.transfer(request, idempotencyKey));
    }

    @PostMapping("/settle-payment/{paymentReference}")
    @Operation(
            summary = "Settle payment atomically",
            description = "Debits source account, credits destination account, records double-entry ledger lines, transitions payment to SUCCESS, and writes outbox event in one ACID transaction."
    )
    public ResponseEntity<LedgerTransactionResponse> settlePayment(
            @PathVariable String paymentReference,
            @Valid @RequestBody SettlePaymentRequest request,
            @RequestHeader(value = PaymentController.IDEMPOTENCY_KEY_HEADER, required = false) String idempotencyKey
    ) {
        return toResponse(ledgerTransactionService.settlePayment(paymentReference, request, idempotencyKey));
    }

    @PostMapping("/{transactionReference}/reverse")
    @Operation(summary = "Reverse a completed transfer or payment settlement")
    public ResponseEntity<LedgerTransactionResponse> reverseTransaction(
            @PathVariable String transactionReference,
            @RequestHeader(value = PaymentController.IDEMPOTENCY_KEY_HEADER, required = false) String idempotencyKey
    ) {
        return toResponse(ledgerTransactionService.reverseTransaction(transactionReference, idempotencyKey));
    }

    @GetMapping("/{transactionReference}")
    @Operation(summary = "Get transaction details joined with double-entry ledger lines")
    public ResponseEntity<LedgerTransactionResponse> getTransaction(@PathVariable String transactionReference) {
        return ResponseEntity.ok(ledgerTransactionService.getTransactionByReference(transactionReference));
    }

    private ResponseEntity<LedgerTransactionResponse> toResponse(TransactionResult result) {
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/v1/transactions/{ref}")
                .buildAndExpand(result.transaction().transactionReference())
                .toUri();
        if (result.replayed()) {
            return ResponseEntity.ok()
                    .location(location)
                    .header(PaymentController.IDEMPOTENCY_REPLAYED_HEADER, "true")
                    .body(result.transaction());
        }
        return ResponseEntity.created(location).body(result.transaction());
    }
}
