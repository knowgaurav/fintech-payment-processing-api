package com.gaurav.payment.service;

import com.gaurav.payment.dto.payment.CreatePaymentRequest;
import com.gaurav.payment.dto.transaction.DepositWithdrawRequest;
import com.gaurav.payment.dto.transaction.SettlePaymentRequest;
import com.gaurav.payment.dto.transaction.TransferRequest;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import org.springframework.stereotype.Component;

@Component
public class RequestHashService {

    public String hashCreatePaymentRequest(CreatePaymentRequest request) {
        return sha256(String.join(
                "|",
                request.orderReference().trim(),
                request.customerId().trim(),
                request.amount().setScale(2, RoundingMode.HALF_UP).toPlainString(),
                request.currency().trim().toUpperCase(Locale.ROOT),
                request.paymentMethod().name()
        ));
    }

    public String hashDepositWithdraw(String operation, DepositWithdrawRequest request) {
        return sha256(String.join(
                "|",
                operation,
                request.accountNumber().trim(),
                request.amount().setScale(2, RoundingMode.HALF_UP).toPlainString()
        ));
    }

    public String hashTransfer(TransferRequest request) {
        return sha256(String.join(
                "|",
                "TRANSFER",
                request.sourceAccountNumber().trim(),
                request.destinationAccountNumber().trim(),
                request.amount().setScale(2, RoundingMode.HALF_UP).toPlainString()
        ));
    }

    public String hashSettlement(String paymentReference, SettlePaymentRequest request) {
        return sha256(String.join(
                "|",
                "SETTLE",
                paymentReference.trim(),
                request.sourceAccountNumber().trim(),
                request.destinationAccountNumber().trim()
        ));
    }

    public String hashReversal(String originalTransactionReference) {
        return sha256("REVERSE|" + originalTransactionReference.trim());
    }

    private String sha256(String canonical) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }
}
