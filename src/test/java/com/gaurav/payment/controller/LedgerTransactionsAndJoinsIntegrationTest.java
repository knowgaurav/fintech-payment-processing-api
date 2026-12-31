package com.gaurav.payment.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.gaurav.payment.TestcontainersConfig;
import com.gaurav.payment.dto.account.AccountResponse;
import com.gaurav.payment.dto.account.AccountStatementEntryResponse;
import com.gaurav.payment.dto.account.CreateAccountRequest;
import com.gaurav.payment.dto.common.PageResponse;
import com.gaurav.payment.dto.customer.CreateCustomerRequest;
import com.gaurav.payment.dto.customer.CustomerFinancialSummaryResponse;
import com.gaurav.payment.dto.payment.CreatePaymentRequest;
import com.gaurav.payment.dto.payment.PaymentDetailResponse;
import com.gaurav.payment.dto.payment.PaymentResponse;
import com.gaurav.payment.dto.transaction.DepositWithdrawRequest;
import com.gaurav.payment.dto.transaction.LedgerTransactionResponse;
import com.gaurav.payment.dto.transaction.SettlePaymentRequest;
import com.gaurav.payment.dto.transaction.TransferRequest;
import com.gaurav.payment.entity.AccountType;
import com.gaurav.payment.entity.KycStatus;
import com.gaurav.payment.entity.LedgerEntryType;
import com.gaurav.payment.entity.LedgerTransactionStatus;
import com.gaurav.payment.entity.LedgerTransactionType;
import com.gaurav.payment.entity.PaymentMethod;
import com.gaurav.payment.entity.PaymentStatus;
import com.gaurav.payment.repository.AccountRepository;
import com.gaurav.payment.repository.LedgerEntryRepository;
import com.gaurav.payment.repository.LedgerTransactionRepository;
import com.gaurav.payment.repository.PaymentRepository;
import com.gaurav.payment.support.DatabaseCleaner;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.ProblemDetail;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class LedgerTransactionsAndJoinsIntegrationTest {

    @Autowired
    private RestTestClient restTestClient;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private LedgerTransactionRepository ledgerTransactionRepository;

    @Autowired
    private LedgerEntryRepository ledgerEntryRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @BeforeEach
    void setUp() {
        databaseCleaner.clean();
    }

    @Test
    void normalizedAccountsSettlementReversalAndMultiTableJoins_shouldReconcileExactly() {
        // 1. Create normalized customers and multi-currency accounts
        createCustomer("CUST-ALICE", "Alice Sharma", "alice@fintech.test");
        createCustomer("MERCH-ACME", "Acme Merchant", "merchant@fintech.test");

        AccountResponse aliceInr = createAccount("CUST-ALICE", AccountType.CUSTOMER_WALLET, "INR", new BigDecimal("5000.00"));
        AccountResponse aliceUsd = createAccount("CUST-ALICE", AccountType.CUSTOMER_WALLET, "USD", new BigDecimal("200.00"));
        AccountResponse merchInr = createAccount("MERCH-ACME", AccountType.MERCHANT_SETTLEMENT, "INR", BigDecimal.ZERO);

        // 2. Deposit additional 1000 INR into Alice's account
        LedgerTransactionResponse deposit = restTestClient.post()
                .uri("/api/v1/transactions/deposit")
                .header("Idempotency-Key", "dep-alice-1")
                .body(new DepositWithdrawRequest(aliceInr.accountNumber(), new BigDecimal("1000.00"), "Top up"))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(LedgerTransactionResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(deposit).isNotNull();
        assertThat(deposit.entries()).hasSize(1);
        assertThat(deposit.entries().getFirst().balanceAfter()).isEqualByComparingTo("6000.00");

        // 3. Create payment linked to CUST-ALICE and settle it atomically in one ACID MySQL transaction
        PaymentResponse payment = restTestClient.post()
                .uri("/api/v1/payments")
                .header("Idempotency-Key", "pay-settle-1")
                .body(new CreatePaymentRequest("ORD-SETTLE-1", "CUST-ALICE", new BigDecimal("1500.00"), "INR", PaymentMethod.UPI))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(PaymentResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(payment).isNotNull();

        LedgerTransactionResponse settlement = restTestClient.post()
                .uri("/api/v1/transactions/settle-payment/{ref}", payment.paymentReference())
                .header("Idempotency-Key", "settle-key-1")
                .body(new SettlePaymentRequest(aliceInr.accountNumber(), merchInr.accountNumber(), "Order settlement"))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(LedgerTransactionResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(settlement).isNotNull();
        assertThat(settlement.transactionType()).isEqualTo(LedgerTransactionType.PAYMENT_SETTLEMENT);
        assertThat(settlement.entries()).hasSize(2);
        assertThat(settlement.entries()).extracting(e -> e.entryType())
                .containsExactly(LedgerEntryType.DEBIT, LedgerEntryType.CREDIT);

        // 4. Verify joined payment details (payment + customer + source/dest accounts + attempts + ledger transactions)
        PaymentDetailResponse details = restTestClient.get()
                .uri("/api/v1/payments/reference/{ref}/details", payment.paymentReference())
                .exchange()
                .expectStatus().isOk()
                .expectBody(PaymentDetailResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(details).isNotNull();
        assertThat(details.payment().status()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(details.customer()).isNotNull();
        assertThat(details.customer().fullName()).isEqualTo("Alice Sharma");
        assertThat(details.sourceAccountNumber()).isEqualTo(aliceInr.accountNumber());
        assertThat(details.destinationAccountNumber()).isEqualTo(merchInr.accountNumber());
        assertThat(details.attempts()).hasSize(1);
        assertThat(details.ledgerTransactions()).hasSize(1);

        // 5. Verify 5-table JOIN account statement for Alice's INR account
        PageResponse<AccountStatementEntryResponse> statement = restTestClient.get()
                .uri("/api/v1/accounts/{acc}/statement?page=0&size=10", aliceInr.accountNumber())
                .exchange()
                .expectStatus().isOk()
                .expectBody(new ParameterizedTypeReference<PageResponse<AccountStatementEntryResponse>>() {})
                .returnResult()
                .getResponseBody();
        assertThat(statement).isNotNull();
        assertThat(statement.totalElements()).isEqualTo(3); // opening deposit + top-up + settlement debit
        AccountStatementEntryResponse latest = statement.content().getFirst();
        assertThat(latest.entryType()).isEqualTo(LedgerEntryType.DEBIT);
        assertThat(latest.balanceAfter()).isEqualByComparingTo("4500.00");
        assertThat(latest.counterpartyAccountNumber()).isEqualTo(merchInr.accountNumber());
        assertThat(latest.paymentReference()).isEqualTo(payment.paymentReference());

        // 6. Verify multi-table JOIN + GROUP BY customer financial summary
        CustomerFinancialSummaryResponse summary = restTestClient.get()
                .uri("/api/v1/customers/{code}/summary", "CUST-ALICE")
                .exchange()
                .expectStatus().isOk()
                .expectBody(CustomerFinancialSummaryResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(summary).isNotNull();
        assertThat(summary.balancesByCurrency()).hasSize(2);
        assertThat(summary.balancesByCurrency().get(0).currency()).isEqualTo("INR");
        assertThat(summary.balancesByCurrency().get(0).totalBalance()).isEqualByComparingTo("4500.00");
        assertThat(summary.balancesByCurrency().get(1).currency()).isEqualTo("USD");
        assertThat(summary.balancesByCurrency().get(1).totalBalance()).isEqualByComparingTo("200.00");
        assertThat(summary.paymentSummary().totalPayments()).isEqualTo(1L);
        assertThat(summary.paymentSummary().successfulPayments()).isEqualTo(1L);
        assertThat(summary.paymentSummary().totalSettledAmount()).isEqualByComparingTo("1500.00");

        // 7. Reverse the settlement transaction atomically (compensating double-entry refund)
        LedgerTransactionResponse refund = restTestClient.post()
                .uri("/api/v1/transactions/{ref}/reverse", settlement.transactionReference())
                .header("Idempotency-Key", "reverse-key-1")
                .exchange()
                .expectStatus().isCreated()
                .expectBody(LedgerTransactionResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(refund).isNotNull();
        assertThat(refund.transactionType()).isEqualTo(LedgerTransactionType.REFUND);
        assertThat(refund.entries()).hasSize(2);

        // Original transaction is marked REVERSED and balances are restored
        LedgerTransactionResponse originalAfterReversal = restTestClient.get()
                .uri("/api/v1/transactions/{ref}", settlement.transactionReference())
                .exchange()
                .expectStatus().isOk()
                .expectBody(LedgerTransactionResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(originalAfterReversal.status()).isEqualTo(LedgerTransactionStatus.REVERSED);

        // Verify double-entry reconciliation in MySQL: SUM(CREDIT) - SUM(DEBIT) == accounts.balance
        BigDecimal aliceBalance = accountRepository.findByAccountNumber(aliceInr.accountNumber()).orElseThrow().getBalance();
        BigDecimal merchBalance = accountRepository.findByAccountNumber(merchInr.accountNumber()).orElseThrow().getBalance();
        assertThat(aliceBalance).isEqualByComparingTo("6000.00");
        assertThat(merchBalance).isEqualByComparingTo("0.00");

        BigDecimal ledgerNetAlice = jdbcTemplate.queryForObject("""
                SELECT COALESCE(SUM(CASE WHEN e.entry_type = 'CREDIT' THEN e.amount ELSE -e.amount END), 0)
                FROM ledger_entries e
                INNER JOIN accounts a ON a.id = e.account_id
                WHERE a.account_number = ?
                """, BigDecimal.class, aliceInr.accountNumber());
        assertThat(ledgerNetAlice).isEqualByComparingTo(aliceBalance);
    }

    @Test
    void failedSettlementDueToInsufficientFunds_shouldRollbackOuterTxAndPersistRequiresNewFailureAudit() {
        createCustomer("CUST-LOW", "Low Balance User", "low@fintech.test");
        createCustomer("MERCH-2", "Merchant Two", "m2@fintech.test");

        AccountResponse lowBalance = createAccount("CUST-LOW", AccountType.CUSTOMER_WALLET, "USD", new BigDecimal("50.00"));
        AccountResponse merchant = createAccount("MERCH-2", AccountType.MERCHANT_SETTLEMENT, "USD", BigDecimal.ZERO);

        PaymentResponse payment = restTestClient.post()
                .uri("/api/v1/payments")
                .body(new CreatePaymentRequest("ORD-FAIL-1", "CUST-LOW", new BigDecimal("500.00"), "USD", PaymentMethod.CARD))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(PaymentResponse.class)
                .returnResult()
                .getResponseBody();

        long entriesBefore = ledgerEntryRepository.count();

        ProblemDetail problem = restTestClient.post()
                .uri("/api/v1/transactions/settle-payment/{ref}", payment.paymentReference())
                .body(new SettlePaymentRequest(lowBalance.accountNumber(), merchant.accountNumber(), "Attempt over balance"))
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectBody(ProblemDetail.class)
                .returnResult()
                .getResponseBody();
        assertThat(problem).isNotNull();
        assertThat(problem.getProperties()).containsEntry("errorCode", "INSUFFICIENT_FUNDS");

        // Outer transaction rolled back completely: balances & payment status unchanged, no ledger entries written
        assertThat(accountRepository.findByAccountNumber(lowBalance.accountNumber()).orElseThrow().getBalance())
                .isEqualByComparingTo("50.00");
        assertThat(accountRepository.findByAccountNumber(merchant.accountNumber()).orElseThrow().getBalance())
                .isEqualByComparingTo("0.00");
        assertThat(paymentRepository.findByPaymentReference(payment.paymentReference()).orElseThrow().getStatus())
                .isEqualTo(PaymentStatus.CREATED);
        assertThat(ledgerEntryRepository.count()).isEqualTo(entriesBefore);

        // REQUIRES_NEW failure audit survived outer rollback
        Integer failedAudits = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ledger_transactions WHERE status = 'FAILED' AND payment_id = ?",
                Integer.class,
                payment.id()
        );
        assertThat(failedAudits).isEqualTo(1);
    }

    @Test
    void concurrentBidirectionalTransfers_shouldNeverDeadlockAndPreserveExactTotalBalance() throws Exception {
        createCustomer("CUST-A", "User A", "a@fintech.test");
        createCustomer("CUST-B", "User B", "b@fintech.test");

        AccountResponse accA = createAccount("CUST-A", AccountType.CUSTOMER_WALLET, "USD", new BigDecimal("1000.00"));
        AccountResponse accB = createAccount("CUST-B", AccountType.CUSTOMER_WALLET, "USD", new BigDecimal("1000.00"));

        int transfersPerDirection = 10;
        int totalThreads = transfersPerDirection * 2;
        ExecutorService pool = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch ready = new CountDownLatch(totalThreads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<LedgerTransactionResponse>> futures = new ArrayList<>();

        for (int i = 0; i < transfersPerDirection; i++) {
            final int idx = i;
            // A -> B
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return restTestClient.post()
                        .uri("/api/v1/transactions/transfer")
                        .header("Idempotency-Key", "a-to-b-" + idx)
                        .body(new TransferRequest(accA.accountNumber(), accB.accountNumber(), new BigDecimal("10.00"), "A->B"))
                        .exchange()
                        .expectStatus().isCreated()
                        .expectBody(LedgerTransactionResponse.class)
                        .returnResult()
                        .getResponseBody();
            }));
            // B -> A simultaneously (classic deadlock scenario without deterministic lock ordering!)
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return restTestClient.post()
                        .uri("/api/v1/transactions/transfer")
                        .header("Idempotency-Key", "b-to-a-" + idx)
                        .body(new TransferRequest(accB.accountNumber(), accA.accountNumber(), new BigDecimal("10.00"), "B->A"))
                        .exchange()
                        .expectStatus().isCreated()
                        .expectBody(LedgerTransactionResponse.class)
                        .returnResult()
                        .getResponseBody();
            }));
        }

        ready.await();
        start.countDown();

        for (Future<LedgerTransactionResponse> future : futures) {
            LedgerTransactionResponse tx = future.get();
            assertThat(tx).isNotNull();
            assertThat(tx.status()).isEqualTo(LedgerTransactionStatus.COMPLETED);
        }
        pool.shutdownNow();

        BigDecimal finalA = accountRepository.findByAccountNumber(accA.accountNumber()).orElseThrow().getBalance();
        BigDecimal finalB = accountRepository.findByAccountNumber(accB.accountNumber()).orElseThrow().getBalance();

        assertThat(finalA).isEqualByComparingTo("1000.00");
        assertThat(finalB).isEqualByComparingTo("1000.00");
        assertThat(finalA.add(finalB)).isEqualByComparingTo("2000.00");
        assertThat(ledgerTransactionRepository.count()).isEqualTo(22); // 2 opening deposits + 20 transfers
        assertThat(ledgerEntryRepository.count()).isEqualTo(42); // 2 opening credits + 20 * 2 double-entry lines

        // Idempotent replay of an already-completed transfer must not double-debit
        restTestClient.post()
                .uri("/api/v1/transactions/transfer")
                .header("Idempotency-Key", "a-to-b-0")
                .body(new TransferRequest(accA.accountNumber(), accB.accountNumber(), new BigDecimal("10.00"), "A->B"))
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals("Idempotency-Replayed", "true");

        // Reusing key with conflicting amount must return 409 Conflict
        restTestClient.post()
                .uri("/api/v1/transactions/transfer")
                .header("Idempotency-Key", "a-to-b-0")
                .body(new TransferRequest(accA.accountNumber(), accB.accountNumber(), new BigDecimal("99.00"), "A->B"))
                .exchange()
                .expectStatus().isEqualTo(409);

        assertThat(accountRepository.findByAccountNumber(accA.accountNumber()).orElseThrow().getBalance())
                .isEqualByComparingTo("1000.00");
    }

    private void createCustomer(String code, String name, String email) {
        restTestClient.post()
                .uri("/api/v1/customers")
                .body(new CreateCustomerRequest(code, name, email, KycStatus.VERIFIED))
                .exchange()
                .expectStatus().isCreated();
    }

    private AccountResponse createAccount(String customerCode, AccountType type, String currency, BigDecimal initial) {
        AccountResponse account = restTestClient.post()
                .uri("/api/v1/accounts")
                .body(new CreateAccountRequest(customerCode, type, currency, initial))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(AccountResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(account).isNotNull();
        return account;
    }
}
