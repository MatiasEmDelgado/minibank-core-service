package com.minibank.minibank.transaction;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;

public record DepositRequest(
        @NotNull(message = "Amount is required")
        @Positive(message = "Amount must be strictly positive")
        @Digits(integer = 17, fraction = 2, message = "Amount can have up to 2 decimal places")
        BigDecimal amount
) {}