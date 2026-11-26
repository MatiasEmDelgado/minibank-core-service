package com.minibank.minibank.account;

import jakarta.validation.constraints.NotNull;

public record CreateAccountRequest(
        @NotNull(message = "Currency is required (ARS or USD)")
        Currency currency
) {}