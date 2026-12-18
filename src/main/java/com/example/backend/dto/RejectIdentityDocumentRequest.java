
package com.example.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RejectIdentityDocumentRequest(

        @NotBlank(message = "A rejection reason is required.")
        @Size(max = 1000, message = "Reason must not exceed 1000 characters.")
        String reason

) {
}
