
package com.example.backend.dto;

import com.example.backend.entity.IdentityDocument;
import com.example.backend.entity.IdentityDocumentType;
import com.example.backend.entity.IdentityVerificationStatus;

import java.time.LocalDateTime;

public record AdminIdentityDocumentResponse(
        Long id,
        IdentityDocumentType documentType,
        String originalFilename,
        String contentType,
        long fileSize,
        IdentityVerificationStatus status,
        String rejectionReason,
        LocalDateTime uploadedAt,
        LocalDateTime reviewedAt,
        boolean duplicateSuspected,
        Long duplicateOfDocumentId
) {

    public static AdminIdentityDocumentResponse from(
            IdentityDocument document
    ) {
        return new AdminIdentityDocumentResponse(
                document.getId(),
                document.getDocumentType(),
                document.getOriginalFilename(),
                document.getContentType(),
                document.getFileSize(),
                document.getStatus(),
                document.getRejectionReason(),
                document.getUploadedAt(),
                document.getReviewedAt(),
                document.isDuplicateSuspected(),
                document.getDuplicateOfDocumentId()
        );
    }
}
