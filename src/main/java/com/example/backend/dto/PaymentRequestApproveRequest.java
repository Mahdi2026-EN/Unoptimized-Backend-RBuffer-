
package com.example.backend.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record PaymentRequestApproveRequest(

        @NotNull(message = "Credit amount is required")
        @DecimalMin(
                value = "0.01",
                message = "Credit amount must be greater than zero"
        )
        BigDecimal creditAmount

) {
}
