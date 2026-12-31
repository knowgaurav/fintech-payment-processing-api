package com.gaurav.payment.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gaurav.payment.exception.ConflictException;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class AccountDomainTest {

    @Test
    void creditAndDebit_whenActiveAndSufficientBalance_shouldUpdateBalanceAccurately() {
        Customer customer = Customer.create("CUST-1", "Alice", "alice@example.com", KycStatus.VERIFIED);
        Account account = Account.open("ACC-1", customer, AccountType.CUSTOMER_WALLET, "inr", new BigDecimal("500"));

        account.credit(new BigDecimal("250.50"));
        assertThat(account.getBalance()).isEqualByComparingTo("750.50");
        assertThat(account.getCurrency()).isEqualTo("INR");

        account.debit(new BigDecimal("100.25"));
        assertThat(account.getBalance()).isEqualByComparingTo("650.25");
    }

    @Test
    void debit_whenInsufficientFunds_shouldThrowConflictAndPreserveBalance() {
        Customer customer = Customer.create("CUST-1", "Alice", "alice@example.com", KycStatus.VERIFIED);
        Account account = Account.open("ACC-1", customer, AccountType.CUSTOMER_WALLET, "USD", new BigDecimal("50.00"));

        assertThatThrownBy(() -> account.debit(new BigDecimal("50.01")))
                .isInstanceOf(ConflictException.class)
                .extracting("errorCode")
                .isEqualTo("INSUFFICIENT_FUNDS");
        assertThat(account.getBalance()).isEqualByComparingTo("50.00");
    }

    @Test
    void creditOrDebit_whenFrozen_shouldThrowConflict() {
        Customer customer = Customer.create("CUST-1", "Alice", "alice@example.com", KycStatus.VERIFIED);
        Account account = Account.open("ACC-1", customer, AccountType.CUSTOMER_WALLET, "USD", new BigDecimal("100.00"));
        account.changeStatus(AccountStatus.FROZEN);

        assertThatThrownBy(() -> account.debit(new BigDecimal("10.00")))
                .isInstanceOf(ConflictException.class)
                .extracting("errorCode")
                .isEqualTo("ACCOUNT_NOT_ACTIVE");
    }

    @Test
    void closeAccount_whenNonZeroBalance_shouldThrowConflict() {
        Customer customer = Customer.create("CUST-1", "Alice", "alice@example.com", KycStatus.VERIFIED);
        Account account = Account.open("ACC-1", customer, AccountType.CUSTOMER_WALLET, "USD", new BigDecimal("1.00"));

        assertThatThrownBy(() -> account.changeStatus(AccountStatus.CLOSED))
                .isInstanceOf(ConflictException.class)
                .extracting("errorCode")
                .isEqualTo("ACCOUNT_NON_ZERO_BALANCE");
    }
}
