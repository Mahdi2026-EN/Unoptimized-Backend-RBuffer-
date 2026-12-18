
package com.example.backend.service;

import com.example.backend.dto.AdminIdentityDocumentResponse;
import com.example.backend.dto.IdentityDocumentResponse;
import com.example.backend.entity.IdentityDocument;
import com.example.backend.entity.IdentityDocumentType;
import com.example.backend.entity.IdentityVerificationStatus;
import com.example.backend.entity.User;
import com.example.backend.entity.Role;
import com.example.backend.entity.UserStatus;
import com.example.backend.repository.IdentityDocumentRepository;
import com.example.backend.repository.UserRepository;
import com.example.backend.service.IdentityDocumentStorageService.StoredFile;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.web.multipart.MultipartFile;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import java.io.IOException;
import java.lang.reflect.Field;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IdentityVerificationServiceTest {

    private static final byte[] TEST_KEY = new byte[32];

    private static final byte[] FILE_BYTES =
            "R-Buffer identity test document".getBytes();

    private static final String CUSTOMER_EMAIL =
            "customer@example.com";

    private static final String ADMIN_EMAIL =
            "admin@example.com";

    @Mock
    private IdentityDocumentRepository documentRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private IdentityDocumentStorageService storageService;

    private IdentityVerificationService service;

    private User customer;
    private User admin;

    @BeforeEach
    void setUp() {
        String encodedKey =
                Base64.getEncoder().encodeToString(TEST_KEY);

        service = new IdentityVerificationService(
                documentRepository,
                userRepository,
                storageService,
                encodedKey
        );

        customer = createUser(1L, CUSTOMER_EMAIL);
        admin = createUser(2L, ADMIN_EMAIL);
    }

    // =========================================================
    // CONSTRUCTOR TESTS
    // =========================================================

    @Test
    void constructorAcceptsValidFingerprintKey() {
        String encodedKey =
                Base64.getEncoder().encodeToString(TEST_KEY);

        assertDoesNotThrow(() ->
                new IdentityVerificationService(
                        documentRepository,
                        userRepository,
                        storageService,
                        encodedKey
                )
        );
    }

    @Test
    void constructorRejectsInvalidBase64Key() {
        assertThrows(
                IllegalStateException.class,
                () -> new IdentityVerificationService(
                        documentRepository,
                        userRepository,
                        storageService,
                        "not-valid-base64!"
                )
        );
    }

    @Test
    void constructorRejectsKeyWithIncorrectLength() {
        String shortKey = Base64.getEncoder()
                .encodeToString(new byte[16]);

        assertThrows(
                IllegalStateException.class,
                () -> new IdentityVerificationService(
                        documentRepository,
                        userRepository,
                        storageService,
                        shortKey
                )
        );
    }

    // =========================================================
    // UPLOAD VALIDATION TESTS
    // =========================================================

    @Test
    void uploadRejectsNullDocumentType() {
        assertThrows(
                IllegalArgumentException.class,
                () -> service.upload(
                        CUSTOMER_EMAIL,
                        null,
                        createFile("passport.jpg")
                )
        );

        verifyNoInteractions(
                userRepository,
                storageService,
                documentRepository
        );
    }

    @Test
    void uploadRejectsMissingUser() throws IOException {
        when(userRepository.findByEmail(CUSTOMER_EMAIL))
                .thenReturn(Optional.empty());

        assertThrows(
                IllegalArgumentException.class,
                () -> service.upload(
                        CUSTOMER_EMAIL,
                        IdentityDocumentType.PASSPORT,
                        createFile("passport.jpg")
                )
        );

        verify(storageService, never()).store(any());
        verify(documentRepository, never()).save(any());
    }

    // =========================================================
    // SUCCESSFUL UPLOAD TESTS
    // =========================================================

    @Test
    void uploadStoresDocumentSuccessfully() throws Exception {
        MultipartFile file = createFile("passport.jpg");

        when(userRepository.findByEmail(CUSTOMER_EMAIL))
                .thenReturn(Optional.of(customer));

        when(storageService.store(file))
                .thenReturn(new StoredFile(
                        "stored-passport.enc",
                        "image/jpeg",
                        FILE_BYTES.length
                ));

        when(documentRepository
                .findFirstByFileHashAndFileHashAlgorithmOrderByUploadedAtAsc(
                        anyString(),
                        eq("HMAC-SHA-256")
                )).thenReturn(Optional.empty());

        when(documentRepository
                .findFirstByFileHashAndFileHashAlgorithmIsNullOrderByUploadedAtAsc(
                        anyString()
                )).thenReturn(Optional.empty());

        when(documentRepository.save(any(IdentityDocument.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        IdentityDocumentResponse response = service.upload(
                CUSTOMER_EMAIL,
                IdentityDocumentType.PASSPORT,
                file
        );

        assertNotNull(response);

        assertEquals(
                IdentityDocumentType.PASSPORT,
                response.documentType()
        );

        assertEquals(
                IdentityVerificationStatus.PENDING,
                response.status()
        );

        ArgumentCaptor<IdentityDocument> captor =
                ArgumentCaptor.forClass(IdentityDocument.class);

        verify(documentRepository).save(captor.capture());

        IdentityDocument savedDocument = captor.getValue();

        assertEquals(customer, savedDocument.getUser());

        assertEquals(
                IdentityDocumentType.PASSPORT,
                savedDocument.getDocumentType()
        );

        assertEquals(
                "passport.jpg",
                savedDocument.getOriginalFilename()
        );

        assertEquals(
                "stored-passport.enc",
                savedDocument.getStoredFilename()
        );

        assertEquals(
                "image/jpeg",
                savedDocument.getContentType()
        );

        assertEquals(
                FILE_BYTES.length,
                savedDocument.getFileSize()
        );

        assertEquals(
                "HMAC-SHA-256",
                savedDocument.getFileHashAlgorithm()
        );

        assertEquals(
                calculateExpectedHmac(),
                savedDocument.getFileHash()
        );

        assertFalse(savedDocument.isDuplicateSuspected());

        assertEquals(
                IdentityVerificationStatus.PENDING,
                savedDocument.getStatus()
        );

        verify(storageService).store(file);
    }

    @Test
    void uploadUsesHmacFingerprintAndLegacySha256Lookup()
            throws Exception {

        MultipartFile file = createFile("passport.jpg");

        when(userRepository.findByEmail(CUSTOMER_EMAIL))
                .thenReturn(Optional.of(customer));

        when(storageService.store(file))
                .thenReturn(new StoredFile(
                        "stored-file.enc",
                        "image/jpeg",
                        FILE_BYTES.length
                ));

        when(documentRepository
                .findFirstByFileHashAndFileHashAlgorithmOrderByUploadedAtAsc(
                        anyString(),
                        eq("HMAC-SHA-256")
                )).thenReturn(Optional.empty());

        when(documentRepository
                .findFirstByFileHashAndFileHashAlgorithmIsNullOrderByUploadedAtAsc(
                        anyString()
                )).thenReturn(Optional.empty());

        when(documentRepository.save(any(IdentityDocument.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.upload(
                CUSTOMER_EMAIL,
                IdentityDocumentType.PASSPORT,
                file
        );

        verify(documentRepository)
                .findFirstByFileHashAndFileHashAlgorithmOrderByUploadedAtAsc(
                        calculateExpectedHmac(),
                        "HMAC-SHA-256"
                );

        verify(documentRepository)
                .findFirstByFileHashAndFileHashAlgorithmIsNullOrderByUploadedAtAsc(
                        calculateExpectedSha256()
                );
    }

    @Test
    void uploadSanitizesPathFromOriginalFilename() throws Exception {
        MultipartFile file =
                createFile("C:\\fakepath\\passport.jpg");

        when(userRepository.findByEmail(CUSTOMER_EMAIL))
                .thenReturn(Optional.of(customer));

        when(storageService.store(file))
                .thenReturn(new StoredFile(
                        "stored-file.enc",
                        "image/jpeg",
                        FILE_BYTES.length
                ));

        stubNoDuplicates();

        when(documentRepository.save(any(IdentityDocument.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.upload(
                CUSTOMER_EMAIL,
                IdentityDocumentType.PASSPORT,
                file
        );

        ArgumentCaptor<IdentityDocument> captor =
                ArgumentCaptor.forClass(IdentityDocument.class);

        verify(documentRepository).save(captor.capture());

        assertEquals(
                "passport.jpg",
                captor.getValue().getOriginalFilename()
        );
    }

    @Test
    void uploadUsesFallbackWhenOriginalFilenameIsNull()
            throws Exception {

        MultipartFile file = createFile(null);

        when(userRepository.findByEmail(CUSTOMER_EMAIL))
                .thenReturn(Optional.of(customer));

        when(storageService.store(file))
                .thenReturn(new StoredFile(
                        "stored-file.enc",
                        "image/jpeg",
                        FILE_BYTES.length
                ));

        stubNoDuplicates();

        when(documentRepository.save(any(IdentityDocument.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.upload(
                CUSTOMER_EMAIL,
                IdentityDocumentType.NATIONAL_ID,
                file
        );

        ArgumentCaptor<IdentityDocument> captor =
                ArgumentCaptor.forClass(IdentityDocument.class);

        verify(documentRepository).save(captor.capture());

        assertEquals(
                "identity-document",
                captor.getValue().getOriginalFilename()
        );
    }

    @Test
    void uploadDetectsDuplicateUsingHmacFingerprint()
            throws Exception {

        MultipartFile file = createFile("passport.jpg");

        IdentityDocument existingDocument = createDocument(
                10L,
                customer,
                IdentityDocumentType.PASSPORT,
                "old-passport.jpg",
                IdentityVerificationStatus.PENDING
        );

        when(userRepository.findByEmail(CUSTOMER_EMAIL))
                .thenReturn(Optional.of(customer));

        when(storageService.store(file))
                .thenReturn(new StoredFile(
                        "new-file.enc",
                        "image/jpeg",
                        FILE_BYTES.length
                ));

        when(documentRepository
                .findFirstByFileHashAndFileHashAlgorithmOrderByUploadedAtAsc(
                        anyString(),
                        eq("HMAC-SHA-256")
                )).thenReturn(Optional.of(existingDocument));

        when(documentRepository
                .findFirstByFileHashAndFileHashAlgorithmIsNullOrderByUploadedAtAsc(
                        anyString()
                )).thenReturn(Optional.empty());

        when(documentRepository.save(any(IdentityDocument.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.upload(
                CUSTOMER_EMAIL,
                IdentityDocumentType.PASSPORT,
                file
        );

        ArgumentCaptor<IdentityDocument> captor =
                ArgumentCaptor.forClass(IdentityDocument.class);

        verify(documentRepository).save(captor.capture());

        IdentityDocument saved = captor.getValue();

        assertTrue(saved.isDuplicateSuspected());

        assertEquals(
                existingDocument.getId(),
                saved.getDuplicateOfDocumentId()
        );
    }

    @Test
    void uploadDetectsLegacyDuplicate() throws Exception {
        MultipartFile file = createFile("passport.jpg");

        IdentityDocument existingDocument = createDocument(
                11L,
                customer,
                IdentityDocumentType.PASSPORT,
                "legacy-passport.jpg",
                IdentityVerificationStatus.PENDING
        );

        when(userRepository.findByEmail(CUSTOMER_EMAIL))
                .thenReturn(Optional.of(customer));

        when(storageService.store(file))
                .thenReturn(new StoredFile(
                        "new-file.enc",
                        "image/jpeg",
                        FILE_BYTES.length
                ));

        when(documentRepository
                .findFirstByFileHashAndFileHashAlgorithmOrderByUploadedAtAsc(
                        anyString(),
                        eq("HMAC-SHA-256")
                )).thenReturn(Optional.empty());

        when(documentRepository
                .findFirstByFileHashAndFileHashAlgorithmIsNullOrderByUploadedAtAsc(
                        anyString()
                )).thenReturn(Optional.of(existingDocument));

        when(documentRepository.save(any(IdentityDocument.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.upload(
                CUSTOMER_EMAIL,
                IdentityDocumentType.PASSPORT,
                file
        );

        ArgumentCaptor<IdentityDocument> captor =
                ArgumentCaptor.forClass(IdentityDocument.class);

        verify(documentRepository).save(captor.capture());

        IdentityDocument saved = captor.getValue();

        assertTrue(saved.isDuplicateSuspected());

        assertEquals(
                existingDocument.getId(),
                saved.getDuplicateOfDocumentId()
        );
    }

    @Test
    void uploadSelectsEarliestMatchingDuplicate() throws Exception {
        MultipartFile file = createFile("passport.jpg");

        IdentityDocument hmacMatch = createDocument(
                12L,
                customer,
                IdentityDocumentType.PASSPORT,
                "hmac-match.jpg",
                IdentityVerificationStatus.PENDING
        );

        IdentityDocument legacyMatch = createDocument(
                13L,
                customer,
                IdentityDocumentType.PASSPORT,
                "legacy-match.jpg",
                IdentityVerificationStatus.PENDING
        );

        // Make the legacy match older.
        setField(
                legacyMatch,
                "uploadedAt",
                hmacMatch.getUploadedAt().minusSeconds(10)
        );

        when(userRepository.findByEmail(CUSTOMER_EMAIL))
                .thenReturn(Optional.of(customer));

        when(storageService.store(file))
                .thenReturn(new StoredFile(
                        "new-file.enc",
                        "image/jpeg",
                        FILE_BYTES.length
                ));

        when(documentRepository
                .findFirstByFileHashAndFileHashAlgorithmOrderByUploadedAtAsc(
                        anyString(),
                        eq("HMAC-SHA-256")
                )).thenReturn(Optional.of(hmacMatch));

        when(documentRepository
                .findFirstByFileHashAndFileHashAlgorithmIsNullOrderByUploadedAtAsc(
                        anyString()
                )).thenReturn(Optional.of(legacyMatch));

        when(documentRepository.save(any(IdentityDocument.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.upload(
                CUSTOMER_EMAIL,
                IdentityDocumentType.PASSPORT,
                file
        );

        ArgumentCaptor<IdentityDocument> captor =
                ArgumentCaptor.forClass(IdentityDocument.class);

        verify(documentRepository).save(captor.capture());

        assertEquals(
                legacyMatch.getId(),
                captor.getValue().getDuplicateOfDocumentId()
        );
    }

    @Test
    void uploadDeletesStoredFileWhenDatabaseOperationFails()
            throws Exception {

        MultipartFile file = createFile("passport.jpg");

        when(userRepository.findByEmail(CUSTOMER_EMAIL))
                .thenReturn(Optional.of(customer));

        when(storageService.store(file))
                .thenReturn(new StoredFile(
                        "stored-file.enc",
                        "image/jpeg",
                        FILE_BYTES.length
                ));

        when(documentRepository
                .findFirstByFileHashAndFileHashAlgorithmOrderByUploadedAtAsc(
                        anyString(),
                        eq("HMAC-SHA-256")
                )).thenThrow(new RuntimeException("Database error"));

        assertThrows(
                RuntimeException.class,
                () -> service.upload(
                        CUSTOMER_EMAIL,
                        IdentityDocumentType.PASSPORT,
                        file
                )
        );

        verify(storageService).delete("stored-file.enc");

        verify(documentRepository, never()).save(any());
    }

    @Test
    void uploadPreservesOriginalExceptionWhenCleanupFails()
            throws Exception {

        MultipartFile file = createFile("passport.jpg");

        when(userRepository.findByEmail(CUSTOMER_EMAIL))
                .thenReturn(Optional.of(customer));

        when(storageService.store(file))
                .thenReturn(new StoredFile(
                        "stored-file.enc",
                        "image/jpeg",
                        FILE_BYTES.length
                ));

        RuntimeException originalException =
                new RuntimeException("Database error");

        when(documentRepository
                .findFirstByFileHashAndFileHashAlgorithmOrderByUploadedAtAsc(
                        anyString(),
                        eq("HMAC-SHA-256")
                )).thenThrow(originalException);

        doThrow(new IOException("Cleanup failed"))
                .when(storageService)
                .delete("stored-file.enc");

        RuntimeException thrown = assertThrows(
                RuntimeException.class,
                () -> service.upload(
                        CUSTOMER_EMAIL,
                        IdentityDocumentType.PASSPORT,
                        file
                )
        );

        assertSame(originalException, thrown);

        assertEquals(1, thrown.getSuppressed().length);

        assertInstanceOf(
                IOException.class,
                thrown.getSuppressed()[0]
        );
    }

    // =========================================================
    // CUSTOMER DOCUMENT TESTS
    // =========================================================

    @Test
    void getMyDocumentsReturnsCustomerDocuments() {
        IdentityDocument document = createDocument(
                20L,
                customer,
                IdentityDocumentType.PASSPORT,
                "passport.jpg",
                IdentityVerificationStatus.PENDING
        );

        when(userRepository.findByEmail(CUSTOMER_EMAIL))
                .thenReturn(Optional.of(customer));

        when(documentRepository.findByUser_IdOrderByUploadedAtDesc(
                customer.getId()
        )).thenReturn(List.of(document));

        List<IdentityDocumentResponse> responses =
                service.getMyDocuments(CUSTOMER_EMAIL);

        assertEquals(1, responses.size());

        assertEquals(
                IdentityDocumentType.PASSPORT,
                responses.get(0).documentType()
        );
    }

    @Test
    void getMyDocumentsReturnsEmptyListWhenNoDocumentsExist() {
        when(userRepository.findByEmail(CUSTOMER_EMAIL))
                .thenReturn(Optional.of(customer));

        when(documentRepository.findByUser_IdOrderByUploadedAtDesc(
                customer.getId()
        )).thenReturn(List.of());

        List<IdentityDocumentResponse> responses =
                service.getMyDocuments(CUSTOMER_EMAIL);

        assertNotNull(responses);
        assertTrue(responses.isEmpty());
    }

    @Test
    void getMyDocumentsRejectsMissingUser() {
        when(userRepository.findByEmail(CUSTOMER_EMAIL))
                .thenReturn(Optional.empty());

        assertThrows(
                IllegalArgumentException.class,
                () -> service.getMyDocuments(CUSTOMER_EMAIL)
        );
    }

    @Test
    void getMyDocumentReturnsOwnedDocument() {
        IdentityDocument document = createDocument(
                21L,
                customer,
                IdentityDocumentType.PASSPORT,
                "passport.jpg",
                IdentityVerificationStatus.PENDING
        );

        when(userRepository.findByEmail(CUSTOMER_EMAIL))
                .thenReturn(Optional.of(customer));

        when(documentRepository.findByIdAndUser_Id(
                21L,
                customer.getId()
        )).thenReturn(Optional.of(document));

        IdentityDocument response =
                service.getMyDocument(CUSTOMER_EMAIL, 21L);

        assertNotNull(response);

        assertEquals(document, response);
        assertEquals(customer, response.getUser());
    }

    @Test
    void getMyDocumentRejectsDocumentNotOwnedOrMissing() {
        when(userRepository.findByEmail(CUSTOMER_EMAIL))
                .thenReturn(Optional.of(customer));

        when(documentRepository.findByIdAndUser_Id(
                99L,
                customer.getId()
        )).thenReturn(Optional.empty());

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> service.getMyDocument(CUSTOMER_EMAIL, 99L)
        );

        assertEquals(
                "Document not found.",
                exception.getMessage()
        );
    }

    @Test
    void getMyDocumentRejectsMissingUser() {
        when(userRepository.findByEmail(CUSTOMER_EMAIL))
                .thenReturn(Optional.empty());

        assertThrows(
                IllegalArgumentException.class,
                () -> service.getMyDocument(CUSTOMER_EMAIL, 21L)
        );

        verify(documentRepository, never())
                .findByIdAndUser_Id(anyLong(), anyLong());
    }

    // =========================================================
    // ADMIN DOCUMENT LISTING AND RETRIEVAL
    // =========================================================

    @Test
    void getDocumentsForAdminReturnsDocumentsByStatus() {
        IdentityDocument document = createDocument(
                30L,
                customer,
                IdentityDocumentType.PASSPORT,
                "passport.jpg",
                IdentityVerificationStatus.PENDING
        );

        when(documentRepository.findByStatusOrderByUploadedAtAsc(
                IdentityVerificationStatus.PENDING
        )).thenReturn(List.of(document));

        List<AdminIdentityDocumentResponse> responses =
                service.getDocumentsForAdmin(
                        IdentityVerificationStatus.PENDING
                );

        assertEquals(1, responses.size());

        assertEquals(
                IdentityVerificationStatus.PENDING,
                responses.get(0).status()
        );

        assertFalse(responses.get(0).duplicateSuspected());
    }

    @Test
    void getDocumentsForAdminReturnsEmptyList() {
        when(documentRepository.findByStatusOrderByUploadedAtAsc(
                IdentityVerificationStatus.APPROVED
        )).thenReturn(List.of());

        List<AdminIdentityDocumentResponse> responses =
                service.getDocumentsForAdmin(
                        IdentityVerificationStatus.APPROVED
                );

        assertNotNull(responses);
        assertTrue(responses.isEmpty());
    }

    @Test
    void getDocumentForAdminReturnsExistingDocument() {
        IdentityDocument document = createDocument(
                31L,
                customer,
                IdentityDocumentType.NATIONAL_ID,
                "national-id.jpg",
                IdentityVerificationStatus.PENDING
        );

        when(documentRepository.findById(31L))
                .thenReturn(Optional.of(document));

        IdentityDocument response =
                service.getDocumentForAdmin(31L);

        assertNotNull(response);
        assertEquals(document, response);

        assertEquals(
                IdentityDocumentType.NATIONAL_ID,
                response.getDocumentType()
        );
    }

    @Test
    void getDocumentForAdminRejectsMissingDocument() {
        when(documentRepository.findById(100L))
                .thenReturn(Optional.empty());

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> service.getDocumentForAdmin(100L)
        );

        assertEquals(
                "Document not found.",
                exception.getMessage()
        );
    }

    // =========================================================
    // ADMIN APPROVAL TESTS
    // =========================================================

    @Test
    void approvePendingDocumentSuccessfully() {
        IdentityDocument document = createDocument(
                40L,
                customer,
                IdentityDocumentType.PASSPORT,
                "passport.jpg",
                IdentityVerificationStatus.PENDING
        );

        when(documentRepository.findByIdForUpdate(40L))
                .thenReturn(Optional.of(document));

        when(userRepository.findByEmail(ADMIN_EMAIL))
                .thenReturn(Optional.of(admin));

        when(documentRepository.save(document))
                .thenReturn(document);

        IdentityDocumentResponse response =
                service.approve(40L, ADMIN_EMAIL);

        assertNotNull(response);

        assertEquals(
                IdentityVerificationStatus.APPROVED,
                response.status()
        );

        assertNull(response.rejectionReason());

        assertEquals(admin, document.getReviewedBy());
        assertNotNull(document.getReviewedAt());

        verify(documentRepository).save(document);
    }

    @Test
    void approveRejectsMissingDocument() {
        when(documentRepository.findByIdForUpdate(41L))
                .thenReturn(Optional.empty());

        assertThrows(
                IllegalArgumentException.class,
                () -> service.approve(41L, ADMIN_EMAIL)
        );

        verify(userRepository, never())
                .findByEmail(ADMIN_EMAIL);
    }

    @Test
    void approveRejectsDocumentThatIsNotPending() {
        IdentityDocument document = createDocument(
                42L,
                customer,
                IdentityDocumentType.PASSPORT,
                "passport.jpg",
                IdentityVerificationStatus.APPROVED
        );

        when(documentRepository.findByIdForUpdate(42L))
                .thenReturn(Optional.of(document));

        assertThrows(
                IllegalStateException.class,
                () -> service.approve(42L, ADMIN_EMAIL)
        );

        verify(userRepository, never())
                .findByEmail(ADMIN_EMAIL);

        verify(documentRepository, never()).save(any());
    }

    @Test
    void approveRejectsMissingAdmin() {
        IdentityDocument document = createDocument(
                43L,
                customer,
                IdentityDocumentType.PASSPORT,
                "passport.jpg",
                IdentityVerificationStatus.PENDING
        );

        when(documentRepository.findByIdForUpdate(43L))
                .thenReturn(Optional.of(document));

        when(userRepository.findByEmail(ADMIN_EMAIL))
                .thenReturn(Optional.empty());

        assertThrows(
                IllegalArgumentException.class,
                () -> service.approve(43L, ADMIN_EMAIL)
        );

        verify(documentRepository, never()).save(any());
    }

    // =========================================================
    // ADMIN REJECTION TESTS
    // =========================================================

    @Test
    void rejectPendingDocumentSuccessfully() {
        IdentityDocument document = createDocument(
                50L,
                customer,
                IdentityDocumentType.NATIONAL_ID,
                "national-id.jpg",
                IdentityVerificationStatus.PENDING
        );

        when(documentRepository.findByIdForUpdate(50L))
                .thenReturn(Optional.of(document));

        when(userRepository.findByEmail(ADMIN_EMAIL))
                .thenReturn(Optional.of(admin));

        when(documentRepository.save(document))
                .thenReturn(document);

        IdentityDocumentResponse response =
                service.reject(
                        50L,
                        ADMIN_EMAIL,
                        "Invalid document"
                );

        assertNotNull(response);

        assertEquals(
                IdentityVerificationStatus.REJECTED,
                response.status()
        );

        assertEquals(
                "Invalid document",
                response.rejectionReason()
        );

        assertEquals(admin, document.getReviewedBy());
        assertNotNull(document.getReviewedAt());

        verify(documentRepository).save(document);
    }

    @Test
    void rejectTrimsRejectionReason() {
        IdentityDocument document = createDocument(
                51L,
                customer,
                IdentityDocumentType.PASSPORT,
                "passport.jpg",
                IdentityVerificationStatus.PENDING
        );

        when(documentRepository.findByIdForUpdate(51L))
                .thenReturn(Optional.of(document));

        when(userRepository.findByEmail(ADMIN_EMAIL))
                .thenReturn(Optional.of(admin));

        when(documentRepository.save(document))
                .thenReturn(document);

        IdentityDocumentResponse response =
                service.reject(
                        51L,
                        ADMIN_EMAIL,
                        "  Invalid image  "
                );

        assertEquals(
                "Invalid image",
                response.rejectionReason()
        );
    }

    @Test
    void rejectRequiresReason() {
        assertThrows(
                IllegalArgumentException.class,
                () -> service.reject(50L, ADMIN_EMAIL, null)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> service.reject(50L, ADMIN_EMAIL, "")
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> service.reject(50L, ADMIN_EMAIL, "   ")
        );

        verifyNoInteractions(
                documentRepository,
                userRepository
        );
    }

    @Test
    void rejectRejectsMissingDocument() {
        when(documentRepository.findByIdForUpdate(52L))
                .thenReturn(Optional.empty());

        assertThrows(
                IllegalArgumentException.class,
                () -> service.reject(
                        52L,
                        ADMIN_EMAIL,
                        "Invalid"
                )
        );

        verify(userRepository, never())
                .findByEmail(ADMIN_EMAIL);
    }

    @Test
    void rejectRejectsDocumentThatIsNotPending() {
        IdentityDocument document = createDocument(
                53L,
                customer,
                IdentityDocumentType.PASSPORT,
                "passport.jpg",
                IdentityVerificationStatus.REJECTED
        );

        when(documentRepository.findByIdForUpdate(53L))
                .thenReturn(Optional.of(document));

        assertThrows(
                IllegalStateException.class,
                () -> service.reject(
                        53L,
                        ADMIN_EMAIL,
                        "Invalid"
                )
        );

        verify(userRepository, never())
                .findByEmail(ADMIN_EMAIL);

        verify(documentRepository, never()).save(any());
    }

    @Test
    void rejectRejectsMissingAdmin() {
        IdentityDocument document = createDocument(
                54L,
                customer,
                IdentityDocumentType.PASSPORT,
                "passport.jpg",
                IdentityVerificationStatus.PENDING
        );

        when(documentRepository.findByIdForUpdate(54L))
                .thenReturn(Optional.of(document));

        when(userRepository.findByEmail(ADMIN_EMAIL))
                .thenReturn(Optional.empty());

        assertThrows(
                IllegalArgumentException.class,
                () -> service.reject(
                        54L,
                        ADMIN_EMAIL,
                        "Invalid"
                )
        );

        verify(documentRepository, never()).save(any());
    }

    // =========================================================
    // HELPER METHODS
    // =========================================================

    private void stubNoDuplicates() {
        when(documentRepository
                .findFirstByFileHashAndFileHashAlgorithmOrderByUploadedAtAsc(
                        anyString(),
                        eq("HMAC-SHA-256")
                )).thenReturn(Optional.empty());

        when(documentRepository
                .findFirstByFileHashAndFileHashAlgorithmIsNullOrderByUploadedAtAsc(
                        anyString()
                )).thenReturn(Optional.empty());
    }

    private User createUser(Long id, String email) {
        User user = new User();

        user.setId(id);
        user.setEmail(email);
        user.setFullName("Test User");

        user.setRole(
                ADMIN_EMAIL.equalsIgnoreCase(email)
                        ? com.example.backend.entity.Role.ADMIN
                        : com.example.backend.entity.Role.USER
        );

        user.setStatus(com.example.backend.entity.UserStatus.APPROVED);

        return user;
    }

    private MultipartFile createFile(String filename)
            throws IOException {

        MultipartFile file = mock(MultipartFile.class);

        // These methods are not used in validation-failure tests.
        // Lenient stubbing prevents unnecessary-stubbing errors there.
        lenient().when(file.getBytes()).thenReturn(FILE_BYTES);
        lenient().when(file.getOriginalFilename()).thenReturn(filename);

        return file;
    }

    private IdentityDocument createDocument(
            Long id,
            User owner,
            IdentityDocumentType type,
            String filename,
            IdentityVerificationStatus status
    ) {
        IdentityDocument document = new IdentityDocument(
                owner,
                type,
                filename,
                "stored-" + id + ".enc",
                "image/jpeg",
                FILE_BYTES.length
        );

        setField(document, "id", id);

        if (status == IdentityVerificationStatus.APPROVED) {
            document.approve(admin);
        } else if (status == IdentityVerificationStatus.REJECTED) {
            document.reject(admin, "Test rejection reason");
        }

        return document;
    }

    private void setField(
            Object target,
            String fieldName,
            Object value
    ) {
        try {
            Field field =
                    target.getClass().getDeclaredField(fieldName);

            field.setAccessible(true);
            field.set(target, value);

        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException(
                    "Could not set test field: " + fieldName,
                    exception
            );
        }
    }

    private String calculateExpectedHmac() {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");

            mac.init(new SecretKeySpec(
                    TEST_KEY,
                    "HmacSHA256"
            ));

            return HexFormat.of().formatHex(
                    mac.doFinal(FILE_BYTES)
            );

        } catch (Exception exception) {
            throw new IllegalStateException(
                    "Could not calculate expected HMAC.",
                    exception
            );
        }
    }

    private String calculateExpectedSha256() {
        try {
            MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            return HexFormat.of().formatHex(
                    digest.digest(FILE_BYTES)
            );

        } catch (Exception exception) {
            throw new IllegalStateException(
                    "Could not calculate expected SHA-256.",
                    exception
            );
        }
    }
}
