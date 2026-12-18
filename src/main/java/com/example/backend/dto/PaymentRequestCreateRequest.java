
package com.example.backend.dto;

import com.example.backend.entity.PaymentCurrency;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record PaymentRequestCreateRequest(

        @NotNull
        @DecimalMin(value = "10", message = "Minimum amount is 10")
        @Digits(integer = 10, fraction = 2,
                message = "Amount may have at most 10 integer and 2 decimal digits")
        BigDecimal amount,

        @NotNull
        PaymentCurrency currency,

        @NotBlank
        String method,

        @NotBlank
        @Size(max = 150)
        String reference,

        @Size(max = 1000)
        String note

) {
}
