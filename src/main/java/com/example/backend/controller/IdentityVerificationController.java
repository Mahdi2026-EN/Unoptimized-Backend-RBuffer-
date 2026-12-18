
package com.example.backend.controller;

import com.example.backend.dto.IdentityDocumentResponse;
import com.example.backend.entity.IdentityDocument;
import com.example.backend.entity.IdentityDocumentType;
import com.example.backend.service.IdentityDocumentStorageService;
import com.example.backend.service.IdentityVerificationService;


import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;

@RestController
@RequestMapping("/api/identity-documents")
public class IdentityVerificationController {

    private final IdentityVerificationService verificationService;
    private final IdentityDocumentStorageService storageService;

    public IdentityVerificationController(
            IdentityVerificationService verificationService,
            IdentityDocumentStorageService storageService
    ) {
        this.verificationService = verificationService;
        this.storageService = storageService;
    }

    // ==========================================
    // APPROVED CUSTOMER: NORMAL IDENTITY UPLOAD
    // ==========================================

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<IdentityDocumentResponse> upload(
            @RequestParam String email,
            @RequestParam("documentType") IdentityDocumentType documentType,
            @RequestParam("file") MultipartFile file
    ) {
        try {
            IdentityDocumentResponse response = verificationService.upload(
                    email,
                    documentType,
                    file
            );

            return ResponseEntity.status(HttpStatus.CREATED).body(response);

        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    exception.getMessage()
            );

        } catch (IllegalStateException exception) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    exception.getMessage()
            );

        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to store the identity document."
            );
        }
    }

    // ==========================================
    // PENDING CUSTOMER: REGISTRATION IDENTITY UPLOAD
    // ==========================================

    @PostMapping(
            value = "/registration",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<IdentityDocumentResponse> uploadDuringRegistration(
            @RequestParam String email,
            @RequestParam("documentType") IdentityDocumentType documentType,
            @RequestParam("file") MultipartFile file
    ) {
        try {
            var user = verificationService.getUserForRegistrationUpload(email);
            IdentityDocumentResponse response = verificationService.uploadForRegistration(
                    user.getId(), user.getEmail(), documentType, file);
            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage());
        } catch (IllegalStateException exception) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, exception.getMessage());
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to store the identity document.");
        }
    }

    // ==========================================
    // CUSTOMER: VIEW OWN DOCUMENTS
    // ==========================================

    @GetMapping("/me")
    public List<IdentityDocumentResponse> getMyDocuments(
            @RequestParam String email
    ) {
        return verificationService.getMyDocuments(
                email
        );
    }

    // ==========================================
    // CUSTOMER: DOWNLOAD OWN DOCUMENT
    // ==========================================

    @GetMapping("/me/{id}/file")
    public ResponseEntity<byte[]> downloadMyDocument(
            @RequestParam String email,
            @PathVariable Long id
    ) {
        IdentityDocument document;

        try {
            document = verificationService.getMyDocument(
                    email,
                    id
            );

        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Document not found."
            );
        }

        return createFileResponse(document);
    }

    // ==========================================
    // SECURE FILE RESPONSE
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
                                    .filename("identity-document-" +
                                            document.getId())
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
