package com.gaurav.payment.service;

import com.gaurav.payment.config.PaymentProperties;
import com.gaurav.payment.dto.payment.CreatePaymentRequest;
import com.gaurav.payment.dto.payment.PaymentAttemptResponse;
import com.gaurav.payment.dto.payment.PaymentCreationResult;
import com.gaurav.payment.dto.payment.PaymentDetailResponse;
import com.gaurav.payment.dto.payment.PaymentResponse;
import com.gaurav.payment.dto.payment.UpdatePaymentStatusRequest;
import com.gaurav.payment.dto.transaction.LedgerTransactionResponse;
import com.gaurav.payment.entity.AttemptStatus;
import com.gaurav.payment.entity.Customer;
import com.gaurav.payment.entity.Payment;
import com.gaurav.payment.entity.PaymentAttempt;
import com.gaurav.payment.entity.PaymentEventType;
import com.gaurav.payment.exception.BadRequestException;
import com.gaurav.payment.exception.ConflictException;
import com.gaurav.payment.exception.ResourceNotFoundException;
import com.gaurav.payment.observability.PaymentMetrics;
import com.gaurav.payment.repository.CustomerRepository;
import com.gaurav.payment.repository.LedgerTransactionRepository;
import com.gaurav.payment.repository.PaymentAttemptRepository;
import com.gaurav.payment.repository.PaymentRepository;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 128;

    private final PaymentRepository paymentRepository;
    private final PaymentAttemptRepository paymentAttemptRepository;
    private final CustomerRepository customerRepository;
    private final LedgerTransactionRepository ledgerTransactionRepository;
    private final OutboxEventWriter outboxEventWriter;
    private final RequestHashService requestHashService;
    private final TransactionTemplate transactionTemplate;
    private final PaymentProperties paymentProperties;
    private final PaymentMetrics paymentMetrics;

    public PaymentService(
            PaymentRepository paymentRepository,
            PaymentAttemptRepository paymentAttemptRepository,
            CustomerRepository customerRepository,
            LedgerTransactionRepository ledgerTransactionRepository,
            OutboxEventWriter outboxEventWriter,
            RequestHashService requestHashService,
            TransactionTemplate transactionTemplate,
            PaymentProperties paymentProperties,
            PaymentMetrics paymentMetrics
    ) {
        this.paymentRepository = paymentRepository;
        this.paymentAttemptRepository = paymentAttemptRepository;
        this.customerRepository = customerRepository;
        this.ledgerTransactionRepository = ledgerTransactionRepository;
        this.outboxEventWriter = outboxEventWriter;
        this.requestHashService = requestHashService;
        this.transactionTemplate = transactionTemplate;
        this.paymentProperties = paymentProperties;
        this.paymentMetrics = paymentMetrics;
    }

    public PaymentCreationResult createPayment(CreatePaymentRequest request, String rawIdempotencyKey) {
        return paymentMetrics.recordPaymentCreation(() -> executeCreatePayment(request, rawIdempotencyKey));
    }

    private PaymentCreationResult executeCreatePayment(CreatePaymentRequest request, String rawIdempotencyKey) {
        String idempotencyKey = normalizeAndValidateIdempotencyKey(rawIdempotencyKey);
        String requestHash = requestHashService.hashCreatePaymentRequest(request);

        if (idempotencyKey != null) {
            Optional<Payment> existing = paymentRepository.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) {
                return resolveIdempotentReplay(existing.get(), idempotencyKey, requestHash);
            }
        }

        try {
            PaymentResponse created = transactionTemplate.execute(status -> {
                String paymentReference = generatePaymentReference();
                Payment payment = Payment.create(
                        paymentReference,
                        request.orderReference(),
                        request.customerId(),
                        request.amount(),
                        request.currency(),
                        request.paymentMethod(),
                        idempotencyKey,
                        requestHash
                );
                customerRepository.findByCustomerCode(request.customerId().trim())
                        .ifPresent(c -> payment.linkNormalizedRelations(c, null, null));
                Payment savedPayment = paymentRepository.saveAndFlush(payment);
                PaymentAttempt initialAttempt = PaymentAttempt.create(savedPayment, 1, AttemptStatus.INITIATED);
                paymentAttemptRepository.save(initialAttempt);
                outboxEventWriter.recordPaymentEvent(savedPayment, PaymentEventType.PAYMENT_CREATED);
                return PaymentResponse.from(savedPayment);
            });
            paymentMetrics.incrementPaymentsCreated();
            log.info("Created payment reference={} orderReference={} amount={} {}",
                    created.paymentReference(), created.orderReference(), created.amount(), created.currency());
            return new PaymentCreationResult(created, false);
        } catch (DataIntegrityViolationException ex) {
            // Concurrent request with identical Idempotency-Key committed first; resolve cleanly in a fresh read.
            if (idempotencyKey != null) {
                Optional<Payment> winning = paymentRepository.findByIdempotencyKey(idempotencyKey);
                if (winning.isPresent()) {
                    return resolveIdempotentReplay(winning.get(), idempotencyKey, requestHash);
                }
            }
            throw ex;
        }
    }

    @Transactional(readOnly = true)
    public PaymentResponse getPaymentById(Long id) {
        Payment payment = paymentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "PAYMENT_NOT_FOUND",
                        "Payment with id %d not found".formatted(id)
                ));
        return PaymentResponse.from(payment);
    }

    @Transactional(readOnly = true)
    public PaymentResponse getPaymentByReference(String paymentReference) {
        Payment payment = paymentRepository.findByPaymentReference(paymentReference)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "PAYMENT_NOT_FOUND",
                        "Payment with reference %s not found".formatted(paymentReference)
                ));
        return PaymentResponse.from(payment);
    }

    @Transactional(readOnly = true)
    public PaymentDetailResponse getPaymentDetails(String paymentReference) {
        Payment payment = paymentRepository.findDetailedByPaymentReference(paymentReference)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "PAYMENT_NOT_FOUND",
                        "Payment with reference %s not found".formatted(paymentReference)
                ));

        Customer customer = payment.getCustomerEntity();
        PaymentDetailResponse.CustomerSummary customerSummary = customer != null
                ? new PaymentDetailResponse.CustomerSummary(
                customer.getCustomerCode(),
                customer.getFullName(),
                customer.getEmail(),
                customer.getKycStatus())
                : null;

        List<PaymentAttemptResponse> attempts = paymentAttemptRepository
                .findByPaymentReferenceOrderByAttemptNumberAsc(paymentReference)
                .stream()
                .map(PaymentAttemptResponse::from)
                .toList();

        List<LedgerTransactionResponse> ledgerTransactions = ledgerTransactionRepository
                .findDetailedByPaymentReference(paymentReference)
                .stream()
                .map(LedgerTransactionResponse::from)
                .toList();

        return new PaymentDetailResponse(
                PaymentResponse.from(payment),
                customerSummary,
                payment.getSourceAccount() != null ? payment.getSourceAccount().getAccountNumber() : null,
                payment.getDestinationAccount() != null ? payment.getDestinationAccount().getAccountNumber() : null,
                attempts,
                ledgerTransactions
        );
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> getPaymentsByOrderReference(String orderReference) {
        return paymentRepository.findByOrderReferenceOrderByCreatedAtDescIdDesc(orderReference)
                .stream()
                .map(PaymentResponse::from)
                .toList();
    }

    @Transactional
    public PaymentResponse updatePaymentStatus(String paymentReference, UpdatePaymentStatusRequest request) {
        Payment payment = paymentRepository.findByPaymentReferenceForUpdate(paymentReference)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "PAYMENT_NOT_FOUND",
                        "Payment with reference %s not found".formatted(paymentReference)
                ));

        PaymentEventType eventType = payment.transitionTo(request.status(), request.failureReason());
        Payment savedPayment = paymentRepository.saveAndFlush(payment);

        PaymentAttempt latestAttempt = paymentAttemptRepository
                .findTopByPaymentIdOrderByAttemptNumberDesc(savedPayment.getId())
                .orElseGet(() -> PaymentAttempt.create(savedPayment, savedPayment.getAttemptCount(), AttemptStatus.INITIATED));
        latestAttempt.updateStatus(request.status().toAttemptStatus(), savedPayment.getFailureReason());
        paymentAttemptRepository.save(latestAttempt);

        outboxEventWriter.recordPaymentEvent(savedPayment, eventType);
        paymentMetrics.incrementStatusTransition(savedPayment.getStatus().name());

        log.info("Updated payment reference={} status={} attempt={}",
                savedPayment.getPaymentReference(), savedPayment.getStatus(), savedPayment.getAttemptCount());
        return PaymentResponse.from(savedPayment);
    }

    @Transactional(readOnly = true)
    public List<PaymentAttemptResponse> getPaymentAttempts(String paymentReference) {
        if (!paymentRepository.existsByPaymentReference(paymentReference)) {
            throw new ResourceNotFoundException(
                    "PAYMENT_NOT_FOUND",
                    "Payment with reference %s not found".formatted(paymentReference)
            );
        }
        return paymentAttemptRepository.findByPaymentReferenceOrderByAttemptNumberAsc(paymentReference)
                .stream()
                .map(PaymentAttemptResponse::from)
                .toList();
    }

    @Transactional
    public PaymentResponse retryFailedPayment(String paymentReference) {
        Payment payment = paymentRepository.findByPaymentReferenceForUpdate(paymentReference)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "PAYMENT_NOT_FOUND",
                        "Payment with reference %s not found".formatted(paymentReference)
                ));

        payment.startRetry(paymentProperties.maxAttempts());
        Payment savedPayment = paymentRepository.saveAndFlush(payment);

        PaymentAttempt retryAttempt = PaymentAttempt.create(
                savedPayment,
                savedPayment.getAttemptCount(),
                AttemptStatus.PROCESSING
        );
        paymentAttemptRepository.save(retryAttempt);

        outboxEventWriter.recordPaymentEvent(savedPayment, PaymentEventType.PAYMENT_RETRIED);
        paymentMetrics.incrementPaymentsRetried();

        log.info("Retrying failed payment reference={} attemptNumber={}",
                savedPayment.getPaymentReference(), savedPayment.getAttemptCount());
        return PaymentResponse.from(savedPayment);
    }

    private PaymentCreationResult resolveIdempotentReplay(
            Payment existing,
            String idempotencyKey,
            String requestHash
    ) {
        if (existing.getRequestHash() != null && !existing.getRequestHash().equals(requestHash)) {
            paymentMetrics.incrementIdempotencyConflicts();
            throw new ConflictException(
                    "IDEMPOTENCY_KEY_CONFLICT",
                    "Idempotency-Key '%s' was already used with a different payment request payload"
                            .formatted(idempotencyKey)
            );
        }
        paymentMetrics.incrementIdempotentReplays();
        log.info("Replaying idempotent payment creation for key={} reference={}",
                idempotencyKey, existing.getPaymentReference());
        return new PaymentCreationResult(PaymentResponse.from(existing), true);
    }

    private String normalizeAndValidateIdempotencyKey(String rawKey) {
        if (rawKey == null) {
            return null;
        }
        String trimmed = rawKey.trim();
        if (trimmed.isEmpty()) {
            throw new BadRequestException(
                    "INVALID_IDEMPOTENCY_KEY",
                    "Idempotency-Key header must not be blank when provided"
            );
        }
        if (trimmed.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw new BadRequestException(
                    "INVALID_IDEMPOTENCY_KEY",
                    "Idempotency-Key header must not exceed %d characters".formatted(MAX_IDEMPOTENCY_KEY_LENGTH)
            );
        }
        return trimmed;
    }

    private String generatePaymentReference() {
        return "PAY-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase(Locale.ROOT);
    }
}
