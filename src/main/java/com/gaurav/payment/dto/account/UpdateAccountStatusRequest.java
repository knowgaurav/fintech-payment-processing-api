package com.gaurav.payment.dto.account;

import com.gaurav.payment.entity.AccountStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateAccountStatusRequest(
        @NotNull(message = "status is required")
        AccountStatus status
) {
}
