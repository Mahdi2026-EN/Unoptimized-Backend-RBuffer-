
package com.example.backend.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "identity_documents",
        indexes = {
                @Index(
                        name = "idx_identity_document_user",
                        columnList = "user_id"
                ),
                @Index(
                        name = "idx_identity_document_status",
                        columnList = "status"
                ),
                @Index(
                        name = "idx_identity_document_file_hash",
                        columnList = "file_hash"
                )
        }
)
public class IdentityDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", nullable = false, length = 30)
    private IdentityDocumentType documentType;

    @Column(name = "original_filename", nullable = false, length = 255)
    private String originalFilename;

    @Column(name = "stored_filename", nullable = false, unique = true, length = 100)
    private String storedFilename;

    @Column(name = "content_type", nullable = false, length = 100)
    private String contentType;

    @Column(name = "file_size", nullable = false)
    private long fileSize;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private IdentityVerificationStatus status =
            IdentityVerificationStatus.PENDING;

    @Column(name = "rejection_reason", length = 1000)
    private String rejectionReason;

    @Column(name = "uploaded_at", nullable = false)
    private LocalDateTime uploadedAt;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by")
    private User reviewedBy;

    // Fingerprint of the original, unencrypted document.
    @Column(name = "file_hash", length = 64)
    private String fileHash;

    // Algorithm used to generate the fingerprint.
    // Existing records have NULL and are treated as legacy SHA-256.
    @Column(name = "file_hash_algorithm", length = 20)
    private String fileHashAlgorithm;

    @Column(name = "duplicate_suspected")
    private Boolean duplicateSuspected = false;

    @Column(name = "duplicate_of_document_id")
    private Long duplicateOfDocumentId;

    protected IdentityDocument() {
    }

    public IdentityDocument(
            User user,
            IdentityDocumentType documentType,
            String originalFilename,
            String storedFilename,
            String contentType,
            long fileSize
    ) {
        this.user = user;
        this.documentType = documentType;
        this.originalFilename = originalFilename;
        this.storedFilename = storedFilename;
        this.contentType = contentType;
        this.fileSize = fileSize;
        this.status = IdentityVerificationStatus.PENDING;
        this.uploadedAt = LocalDateTime.now();
        this.duplicateSuspected = false;
    }

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public IdentityDocumentType getDocumentType() {
        return documentType;
    }

    public String getOriginalFilename() {
        return originalFilename;
    }

    public String getStoredFilename() {
        return storedFilename;
    }

    public String getContentType() {
        return contentType;
    }

    public long getFileSize() {
        return fileSize;
    }

    public IdentityVerificationStatus getStatus() {
        return status;
    }

    public String getRejectionReason() {
        return rejectionReason;
    }

    public LocalDateTime getUploadedAt() {
        return uploadedAt;
    }

    public LocalDateTime getReviewedAt() {
        return reviewedAt;
    }

    public User getReviewedBy() {
        return reviewedBy;
    }

    public String getFileHash() {
        return fileHash;
    }

    public String getFileHashAlgorithm() {
        return fileHashAlgorithm;
    }

    public boolean isDuplicateSuspected() {
        return Boolean.TRUE.equals(duplicateSuspected);
    }

    public Long getDuplicateOfDocumentId() {
        return duplicateOfDocumentId;
    }

    public void setFileHash(String fileHash, String algorithm) {
        this.fileHash = fileHash;
        this.fileHashAlgorithm = algorithm;
    }

    public void markDuplicate(Long matchingDocumentId) {
        this.duplicateSuspected = true;
        this.duplicateOfDocumentId = matchingDocumentId;
    }

    public void clearDuplicateFlag() {
        this.duplicateSuspected = false;
        this.duplicateOfDocumentId = null;
    }

    public void approve(User admin) {
        this.status = IdentityVerificationStatus.APPROVED;
        this.rejectionReason = null;
        this.reviewedBy = admin;
        this.reviewedAt = LocalDateTime.now();
    }

    public void reject(User admin, String reason) {
        this.status = IdentityVerificationStatus.REJECTED;
        this.rejectionReason = reason;
        this.reviewedBy = admin;
        this.reviewedAt = LocalDateTime.now();
    }
}
