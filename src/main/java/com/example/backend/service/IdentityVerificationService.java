
package com.example.backend.service;

import com.example.backend.dto.AdminIdentityDocumentResponse;
import com.example.backend.dto.IdentityDocumentResponse;
import com.example.backend.entity.IdentityDocument;
import com.example.backend.entity.IdentityDocumentType;
import com.example.backend.entity.IdentityVerificationStatus;
import com.example.backend.entity.Role;
import com.example.backend.entity.User;
import com.example.backend.entity.UserStatus;
import com.example.backend.repository.IdentityDocumentRepository;
import com.example.backend.repository.UserRepository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

@Service
public class IdentityVerificationService {

    private static final String HMAC_ALGORITHM = "HMAC-SHA-256";

    private final IdentityDocumentRepository documentRepository;
    private final UserRepository userRepository;
    private final IdentityDocumentStorageService storageService;
    private final SecretKeySpec fingerprintSecretKey;

    public IdentityVerificationService(
            IdentityDocumentRepository documentRepository,
            UserRepository userRepository,
            IdentityDocumentStorageService storageService,
            @Value("${app.identity.fingerprint.key}") String fingerprintKey
    ) {
        this.documentRepository = documentRepository;
        this.userRepository = userRepository;
        this.storageService = storageService;

        try {
            byte[] keyBytes = Base64.getDecoder().decode(fingerprintKey);

            if (keyBytes.length != 32) {
                throw new IllegalStateException(
                        "Identity fingerprint key must contain exactly 32 bytes."
                );
            }

            this.fingerprintSecretKey =
                    new SecretKeySpec(keyBytes, "HmacSHA256");

        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(
                    "Identity fingerprint key must be valid Base64.",
                    exception
            );
        }
    }

    // ==========================================
    // APPROVED CUSTOMER: NORMAL IDENTITY UPLOAD
    // ==========================================

    @Transactional
    public IdentityDocumentResponse upload(
            String email,
            IdentityDocumentType documentType,
            MultipartFile file
    ) throws IOException {
        if (documentType == null) {
            throw new IllegalArgumentException("Document type is required.");
        }

        User user = userRepository.findByEmail(email)
                .orElseThrow(() ->
                        new IllegalArgumentException("User not found.")
                );

        requireCustomerRole(user);

        if (user.getStatus() != UserStatus.APPROVED) {
            throw new IllegalStateException(
                    "Only approved customers can upload identity documents through this endpoint."
            );
        }

        return storeDocument(user, documentType, file);
    }

    @Transactional(readOnly = true)
    public User getUserForRegistrationUpload(String email) {
        User user = userRepository.findByEmail(UserService.normalizeEmail(email))
                .orElseThrow(() -> new IllegalArgumentException("User not found."));
        requireCustomerRole(user);
        if (user.getStatus() != UserStatus.PENDING) {
            throw new IllegalStateException("Registration uploads are only available to pending customers.");
        }
        return user;
    }

    // ==========================================
    // PENDING CUSTOMER: REGISTRATION IDENTITY UPLOAD
    // ==========================================

    @Transactional
    public IdentityDocumentResponse uploadForRegistration(
            Long userId,
            String email,
            IdentityDocumentType documentType,
            MultipartFile file
    ) throws IOException {

        if (userId == null || email == null || email.isBlank()) {
            throw new IllegalArgumentException(
                    "Registration identity token information is invalid."
            );
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() ->
                        new IllegalArgumentException("User not found.")
                );

        // Verify that the token's email belongs to the same database user.
        if (user.getEmail() == null
                || !user.getEmail().equalsIgnoreCase(email.trim())) {

            throw new IllegalArgumentException(
                    "Registration identity token does not match the user."
            );
        }

        requireCustomerRole(user);

        // Registration uploads are exclusively for pending customers.
        if (user.getStatus() != UserStatus.PENDING) {
            throw new IllegalStateException(
                    "Registration identity upload is only available to pending customers."
            );
        }

        return storeDocument(user, documentType, file);
    }

    // ==========================================
    // SHARED SECURE DOCUMENT STORAGE
    // ==========================================

    private IdentityDocumentResponse storeDocument(
            User user,
            IdentityDocumentType documentType,
            MultipartFile file
    ) throws IOException {

        if (documentType == null) {
            throw new IllegalArgumentException(
                    "Document type is required."
            );
        }

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException(
                    "Identity document file is required."
            );
        }

        // Read the original, unencrypted file bytes.
        byte[] fileBytes = file.getBytes();

        // New fingerprints use keyed HMAC-SHA-256.
        String fileHash = calculateHmacSha256(fileBytes);

        // Calculate legacy SHA-256 temporarily so that old records
        // remain detectable during the migration period.
        String legacySha256 = calculateSha256(fileBytes);

        // Existing storage service encrypts and stores the file.
        IdentityDocumentStorageService.StoredFile storedFile =
                storageService.store(file);

        try {
            IdentityDocument document = new IdentityDocument(
                    user,
                    documentType,
                    safeOriginalFilename(file.getOriginalFilename()),
                    storedFile.filename(),
                    storedFile.contentType(),
                    storedFile.size()
            );

            // Store only the new keyed fingerprint.
            document.setFileHash(fileHash, HMAC_ALGORITHM);

            // Search both new HMAC records and old SHA-256 records.
            Optional<IdentityDocument> matchingHmac =
                    documentRepository
                            .findFirstByFileHashAndFileHashAlgorithmOrderByUploadedAtAsc(
                                    fileHash,
                                    HMAC_ALGORITHM
                            );

            Optional<IdentityDocument> matchingLegacy =
                    documentRepository
                            .findFirstByFileHashAndFileHashAlgorithmIsNullOrderByUploadedAtAsc(
                                    legacySha256
                            );

            // Select the earliest matching document, if any.
            Optional<IdentityDocument> matchingDocument =
                    Stream.of(matchingHmac, matchingLegacy)
                            .flatMap(Optional::stream)
                            .min(
                                    Comparator.comparing(
                                            IdentityDocument::getUploadedAt
                                    )
                            );

            // Flag the new document for admin review.
            // Duplicate uploads are not automatically rejected.
            matchingDocument.ifPresent(existingDocument ->
                    document.markDuplicate(existingDocument.getId())
            );

            IdentityDocument savedDocument = documentRepository.save(document);

            // A database commit can fail after this method returns. Register
            // cleanup so the encrypted file is not orphaned on transaction rollback.
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(
                        new TransactionSynchronization() {
                            @Override
                            public void afterCompletion(int status) {
                                if (status != TransactionSynchronization.STATUS_COMMITTED) {
                                    deleteStoredFileQuietly(storedFile.filename());
                                }
                            }
                        }
                );
            }

            return IdentityDocumentResponse.from(savedDocument);

        } catch (RuntimeException exception) {

            // Remove the encrypted file if database saving fails.
            try {
                storageService.delete(storedFile.filename());
            } catch (IOException cleanupException) {
                exception.addSuppressed(cleanupException);
            }

            throw exception;
        }
    }

    private void deleteStoredFileQuietly(String filename) {
        try {
            storageService.delete(filename);
        } catch (IOException ignored) {
            // Preserve the original transaction failure; cleanup can be retried operationally.
        }
    }

    // ==========================================
    // VERIFY CUSTOMER ROLE
    // ==========================================

    private void requireCustomerRole(User user) {

        if (user.getRole() != Role.USER) {
            throw new IllegalStateException(
                    "Only customer accounts can upload identity documents."
            );
        }
    }

    // ==========================================
    // HMAC-SHA-256 FINGERPRINT
    // ==========================================

    private String calculateHmacSha256(byte[] fileBytes) {

        try {
            Mac mac = Mac.getInstance("HmacSHA256");

            mac.init(fingerprintSecretKey);

            byte[] hashBytes = mac.doFinal(fileBytes);

            return HexFormat.of().formatHex(hashBytes);

        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException(
                    "Could not calculate identity document fingerprint.",
                    exception
            );
        }
    }

    // ==========================================
    // LEGACY SHA-256 COMPATIBILITY
    // ==========================================

    private String calculateSha256(byte[] fileBytes) {

        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");

            byte[] hashBytes = digest.digest(fileBytes);

            return HexFormat.of().formatHex(hashBytes);

        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(
                    "SHA-256 algorithm is not available.",
                    exception
            );
        }
    }

    // ==========================================
    // CUSTOMER: VIEW OWN DOCUMENTS
    // ==========================================

    @Transactional(readOnly = true)
    public List<IdentityDocumentResponse> getMyDocuments(String email) {

        User user = findUser(email);

        return documentRepository
                .findByUser_IdOrderByUploadedAtDesc(user.getId())
                .stream()
                .map(IdentityDocumentResponse::from)
                .toList();
    }

    // ==========================================
    // CUSTOMER: ACCESS OWN DOCUMENT
    // ==========================================

    @Transactional(readOnly = true)
    public IdentityDocument getMyDocument(
            String email,
            Long documentId
    ) {
        User user = findUser(email);

        return documentRepository
                .findByIdAndUser_Id(documentId, user.getId())
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Document not found."
                        )
                );
    }

    // ==========================================
    // ADMIN: VIEW DOCUMENTS WITH DUPLICATE FLAGS
    // ==========================================

    @Transactional(readOnly = true)
    public List<AdminIdentityDocumentResponse> getDocumentsForAdmin(
            IdentityVerificationStatus status
    ) {
        return documentRepository
                .findByStatusOrderByUploadedAtAsc(status)
                .stream()
                .map(AdminIdentityDocumentResponse::from)
                .toList();
    }

    // ==========================================
    // ADMIN: ACCESS DOCUMENT FILE
    // ==========================================

    @Transactional(readOnly = true)
    public IdentityDocument getDocumentForAdmin(Long documentId) {

        return documentRepository.findById(documentId)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Document not found."
                        )
                );
    }

    // ==========================================
    // ADMIN: APPROVE DOCUMENT
    // ==========================================

    @Transactional
    public IdentityDocumentResponse approve(
            Long documentId,
            String adminEmail
    ) {
        IdentityDocument document = getPendingDocument(documentId);
        User admin = findUser(adminEmail);

        document.approve(admin);

        return IdentityDocumentResponse.from(
                documentRepository.save(document)
        );
    }

    // ==========================================
    // ADMIN: REJECT DOCUMENT
    // ==========================================

    @Transactional
    public IdentityDocumentResponse reject(
            Long documentId,
            String adminEmail,
            String reason
    ) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException(
                    "A rejection reason is required."
            );
        }

        IdentityDocument document = getPendingDocument(documentId);
        User admin = findUser(adminEmail);

        document.reject(admin, reason.trim());

        return IdentityDocumentResponse.from(
                documentRepository.save(document)
        );
    }

    // ==========================================
    // FIND PENDING DOCUMENT
    // ==========================================

    private IdentityDocument getPendingDocument(Long documentId) {

        IdentityDocument document = documentRepository.findByIdForUpdate(documentId)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Document not found."
                        )
                );

        if (document.getStatus() != IdentityVerificationStatus.PENDING) {
            throw new IllegalStateException(
                    "Only pending documents can be reviewed."
            );
        }

        return document;
    }

    // ==========================================
    // FIND USER
    // ==========================================

    private User findUser(String email) {

        return userRepository.findByEmail(email)
                .orElseThrow(() ->
                        new IllegalArgumentException("User not found.")
                );
    }

    // ==========================================
    // SANITIZE ORIGINAL FILENAME
    // ==========================================

    private String safeOriginalFilename(String filename) {

        if (filename == null || filename.isBlank()) {
            return "identity-document";
        }

        String cleaned = filename.replace("\\", "/");

        cleaned = cleaned.substring(
                cleaned.lastIndexOf('/') + 1
        );

        if (cleaned.length() > 255) {
            cleaned = cleaned.substring(cleaned.length() - 255);
        }

        return cleaned;
    }
}
