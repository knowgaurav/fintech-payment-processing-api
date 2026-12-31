package com.gaurav.payment.service;

import com.gaurav.payment.dto.account.AccountResponse;
import com.gaurav.payment.dto.account.AccountStatementEntryResponse;
import com.gaurav.payment.dto.account.CreateAccountRequest;
import com.gaurav.payment.dto.account.UpdateAccountStatusRequest;
import com.gaurav.payment.dto.common.PageResponse;
import com.gaurav.payment.dto.customer.CreateCustomerRequest;
import com.gaurav.payment.dto.customer.CurrencyBalanceSummary;
import com.gaurav.payment.dto.customer.CustomerFinancialSummaryResponse;
import com.gaurav.payment.dto.customer.CustomerPaymentSummary;
import com.gaurav.payment.dto.customer.CustomerResponse;
import com.gaurav.payment.entity.Account;
import com.gaurav.payment.entity.Customer;
import com.gaurav.payment.entity.LedgerEntryType;
import com.gaurav.payment.entity.LedgerTransaction;
import com.gaurav.payment.entity.LedgerTransactionType;
import com.gaurav.payment.exception.ConflictException;
import com.gaurav.payment.exception.ResourceNotFoundException;
import com.gaurav.payment.repository.AccountRepository;
import com.gaurav.payment.repository.CustomerRepository;
import com.gaurav.payment.repository.LedgerEntryRepository;
import com.gaurav.payment.repository.LedgerTransactionRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CustomerAccountService {

    private final CustomerRepository customerRepository;
    private final AccountRepository accountRepository;
    private final LedgerTransactionRepository ledgerTransactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    public CustomerAccountService(
            CustomerRepository customerRepository,
            AccountRepository accountRepository,
            LedgerTransactionRepository ledgerTransactionRepository,
            LedgerEntryRepository ledgerEntryRepository
    ) {
        this.customerRepository = customerRepository;
        this.accountRepository = accountRepository;
        this.ledgerTransactionRepository = ledgerTransactionRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
    }

    @Transactional
    public CustomerResponse createCustomer(CreateCustomerRequest request) {
        String code = request.customerCode().trim();
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (customerRepository.existsByCustomerCode(code)) {
            throw new ConflictException(
                    "CUSTOMER_ALREADY_EXISTS",
                    "Customer with code '%s' already exists".formatted(code)
            );
        }
        if (customerRepository.existsByEmail(email)) {
            throw new ConflictException(
                    "CUSTOMER_EMAIL_EXISTS",
                    "Customer with email '%s' already exists".formatted(email)
            );
        }

        Customer saved = customerRepository.saveAndFlush(
                Customer.create(code, request.fullName(), email, request.kycStatus())
        );
        return CustomerResponse.from(saved, List.of());
    }

    public CustomerResponse getCustomer(String customerCode) {
        Customer customer = customerRepository.findByCustomerCode(customerCode)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "CUSTOMER_NOT_FOUND",
                        "Customer with code '%s' not found".formatted(customerCode)
                ));
        List<AccountResponse> accounts = accountRepository
                .findByCustomerCustomerCodeOrderByCreatedAtAscIdAsc(customerCode)
                .stream()
                .map(AccountResponse::from)
                .toList();
        return CustomerResponse.from(customer, accounts);
    }

    public CustomerFinancialSummaryResponse getCustomerFinancialSummary(String customerCode) {
        Customer customer = customerRepository.findByCustomerCode(customerCode)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "CUSTOMER_NOT_FOUND",
                        "Customer with code '%s' not found".formatted(customerCode)
                ));

        List<CurrencyBalanceSummary> balances = customerRepository.findCurrencyBalancesByCustomerCode(customerCode);
        CustomerPaymentSummary paymentSummary = customerRepository.findPaymentSummaryByCustomerCode(customerCode)
                .orElse(new CustomerPaymentSummary(0L, 0L, BigDecimal.ZERO));

        return new CustomerFinancialSummaryResponse(
                customer.getCustomerCode(),
                customer.getFullName(),
                customer.getEmail(),
                customer.getKycStatus(),
                balances,
                paymentSummary
        );
    }

    @Transactional
    public AccountResponse createAccount(CreateAccountRequest request) {
        Customer customer = customerRepository.findByCustomerCode(request.customerCode().trim())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "CUSTOMER_NOT_FOUND",
                        "Customer with code '%s' not found".formatted(request.customerCode())
                ));

        String accountNumber = "ACC-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12)
                .toUpperCase(Locale.ROOT);
        Account account = accountRepository.saveAndFlush(Account.open(
                accountNumber,
                customer,
                request.accountType(),
                request.currency(),
                request.initialBalance()
        ));

        // Record opening balance in the double-entry ledger so entries always reconcile to account balance
        if (account.getBalance().compareTo(BigDecimal.ZERO) > 0) {
            String txRef = "TXN-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16)
                    .toUpperCase(Locale.ROOT);
            LedgerTransaction openingTx = LedgerTransaction.completed(
                    txRef,
                    LedgerTransactionType.DEPOSIT,
                    null,
                    null,
                    account,
                    account.getBalance(),
                    account.getCurrency(),
                    "Opening account deposit",
                    null,
                    null
            );
            openingTx.addEntry(account, LedgerEntryType.CREDIT, account.getBalance(), account.getBalance());
            ledgerTransactionRepository.save(openingTx);
        }

        return AccountResponse.from(account);
    }

    public AccountResponse getAccount(String accountNumber) {
        Account account = accountRepository.findWithCustomerByAccountNumber(accountNumber)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "ACCOUNT_NOT_FOUND",
                        "Account '%s' not found".formatted(accountNumber)
                ));
        return AccountResponse.from(account);
    }

    public PageResponse<AccountStatementEntryResponse> getAccountStatement(String accountNumber, Pageable pageable) {
        if (!accountRepository.existsByAccountNumber(accountNumber)) {
            throw new ResourceNotFoundException(
                    "ACCOUNT_NOT_FOUND",
                    "Account '%s' not found".formatted(accountNumber)
            );
        }
        return PageResponse.from(ledgerEntryRepository.findAccountStatement(accountNumber, pageable));
    }

    @Transactional
    public AccountResponse updateAccountStatus(String accountNumber, UpdateAccountStatusRequest request) {
        Account account = accountRepository.findByAccountNumberForUpdate(accountNumber)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "ACCOUNT_NOT_FOUND",
                        "Account '%s' not found".formatted(accountNumber)
                ));
        account.changeStatus(request.status());
        Account saved = accountRepository.saveAndFlush(account);
        // Trigger customer load inside transaction for DTO mapping
        saved.getCustomer().getCustomerCode();
        return AccountResponse.from(saved);
    }
}
