package com.gaurav.payment.config;

import com.gaurav.payment.dto.account.CreateAccountRequest;
import com.gaurav.payment.dto.customer.CreateCustomerRequest;
import com.gaurav.payment.dto.payment.CreatePaymentRequest;
import com.gaurav.payment.dto.payment.UpdatePaymentStatusRequest;
import com.gaurav.payment.dto.transaction.SettlePaymentRequest;
import com.gaurav.payment.entity.AccountType;
import com.gaurav.payment.entity.KycStatus;
import com.gaurav.payment.entity.PaymentMethod;
import com.gaurav.payment.entity.PaymentStatus;
import com.gaurav.payment.repository.CustomerRepository;
import com.gaurav.payment.repository.PaymentRepository;
import com.gaurav.payment.service.CustomerAccountService;
import com.gaurav.payment.service.LedgerTransactionService;
import com.gaurav.payment.service.PaymentService;
import java.math.BigDecimal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("dev")
public class DevDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevDataSeeder.class);

    private final PaymentRepository paymentRepository;
    private final CustomerRepository customerRepository;
    private final PaymentService paymentService;
    private final CustomerAccountService customerAccountService;
    private final LedgerTransactionService ledgerTransactionService;

    public DevDataSeeder(
            PaymentRepository paymentRepository,
            CustomerRepository customerRepository,
            PaymentService paymentService,
            CustomerAccountService customerAccountService,
            LedgerTransactionService ledgerTransactionService
    ) {
        this.paymentRepository = paymentRepository;
        this.customerRepository = customerRepository;
        this.paymentService = paymentService;
        this.customerAccountService = customerAccountService;
        this.ledgerTransactionService = ledgerTransactionService;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (paymentRepository.count() > 0 || customerRepository.count() > 0) {
            return;
        }

        customerAccountService.createCustomer(
                new CreateCustomerRequest("CUST-001", "Alice Sharma", "alice@example.com", KycStatus.VERIFIED)
        );
        customerAccountService.createCustomer(
                new CreateCustomerRequest("MERCH-001", "Acme Commerce Pvt Ltd", "settlements@acme.example.com", KycStatus.VERIFIED)
        );

        var aliceInr = customerAccountService.createAccount(
                new CreateAccountRequest("CUST-001", AccountType.CUSTOMER_WALLET, "INR", new BigDecimal("10000.00"))
        );
        var merchantInr = customerAccountService.createAccount(
                new CreateAccountRequest("MERCH-001", AccountType.MERCHANT_SETTLEMENT, "INR", BigDecimal.ZERO)
        );

        var settledPayment = paymentService.createPayment(
                new CreatePaymentRequest("ORD-DEV-1001", "CUST-001", new BigDecimal("1499.00"), "INR", PaymentMethod.UPI),
                "dev-seed-key-1001"
        ).payment();
        ledgerTransactionService.settlePayment(
                settledPayment.paymentReference(),
                new SettlePaymentRequest(aliceInr.accountNumber(), merchantInr.accountNumber(), "Dev seed order settlement"),
                "dev-seed-settle-1001"
        );

        var failed = paymentService.createPayment(
                new CreatePaymentRequest("ORD-DEV-1002", "CUST-001", new BigDecimal("299.50"), "USD", PaymentMethod.CARD),
                "dev-seed-key-1002"
        ).payment();
        paymentService.updatePaymentStatus(failed.paymentReference(), new UpdatePaymentStatusRequest(PaymentStatus.PROCESSING, null));
        paymentService.updatePaymentStatus(failed.paymentReference(), new UpdatePaymentStatusRequest(PaymentStatus.FAILED, "Issuer declined transaction"));

        log.info("Seeded dev customers, accounts ({} -> {}), settled payment {}, and failed payment {}",
                aliceInr.accountNumber(), merchantInr.accountNumber(),
                settledPayment.paymentReference(), failed.paymentReference());
    }
}
