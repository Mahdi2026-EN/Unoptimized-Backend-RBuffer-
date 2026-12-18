
package com.example.backend.controller;

import com.example.backend.dto.AdminIdentityDocumentResponse;
import com.example.backend.dto.IdentityDocumentResponse;
import com.example.backend.dto.RejectIdentityDocumentRequest;
import com.example.backend.entity.IdentityDocument;
import com.example.backend.entity.IdentityVerificationStatus;
import com.example.backend.service.IdentityDocumentStorageService;
import com.example.backend.service.IdentityVerificationService;

import jakarta.validation.Valid;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;

@RestController
@RequestMapping("/api/admin/identity-documents")
public class AdminIdentityVerificationController {

    private final IdentityVerificationService verificationService;
    private final IdentityDocumentStorageService storageService;

    public AdminIdentityVerificationController(
            IdentityVerificationService verificationService,
            IdentityDocumentStorageService storageService
    ) {
        this.verificationService = verificationService;
        this.storageService = storageService;
    }

    // ==========================================
    // ADMIN: LIST IDENTITY DOCUMENTS
    // Includes duplicate warning information.
    // ==========================================

    @GetMapping
    public List<AdminIdentityDocumentResponse> getDocuments(
            @RequestParam(defaultValue = "PENDING")
            IdentityVerificationStatus status
    ) {
        return verificationService.getDocumentsForAdmin(status);
    }

    // ==========================================
    // ADMIN: VIEW / DOWNLOAD DOCUMENT FILE
    // ==========================================

    @GetMapping("/{id}/file")
    public ResponseEntity<byte[]> downloadDocument(
            @PathVariable Long id
    ) {
        IdentityDocument document =
                verificationService.getDocumentForAdmin(id);

        return createFileResponse(document);
    }

    // ==========================================
    // ADMIN: APPROVE DOCUMENT
    // ==========================================

    @PatchMapping("/{id}/approve")
    public IdentityDocumentResponse approve(
            @PathVariable Long id,
            @RequestParam(defaultValue = "system") String reviewedBy
    ) {
        try {
            return verificationService.approve(
                    id,
                    reviewedBy
            );

        } catch (IllegalArgumentException | IllegalStateException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    exception.getMessage()
            );
        }
    }

    // ==========================================
    // ADMIN: REJECT DOCUMENT
    // ==========================================

    @PatchMapping("/{id}/reject")
    public IdentityDocumentResponse reject(
            @PathVariable Long id,
            @RequestParam(defaultValue = "system") String reviewedBy,
            @Valid @RequestBody RejectIdentityDocumentRequest request
    ) {
        try {
            return verificationService.reject(
                    id,
                    reviewedBy,
                    request.reason()
            );

        } catch (IllegalArgumentException | IllegalStateException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    exception.getMessage()
            );
        }
    }

    // ==========================================
    // PRIVATE: CREATE SECURE FILE RESPONSE
    // ==========================================

    private ResponseEntity<byte[]> createFileResponse(
            IdentityDocument document
    ) {
        try {
            byte[] bytes = storageService.read(
                    document.getStoredFilename()
            );

            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType(
                            document.getContentType()
                    ))
                    .header(
                            HttpHeaders.CONTENT_DISPOSITION,
                            ContentDisposition.attachment()
                                    .filename(
                                            "identity-document-" +
                                                    document.getId()
                                    )
                                    .build()
                                    .toString()
                    )
                    .header("X-Content-Type-Options", "nosniff")
                    .body(bytes);

        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to read identity document."
            );
        }
    }
}
