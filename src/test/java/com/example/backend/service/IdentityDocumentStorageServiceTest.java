package com.example.backend.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class IdentityDocumentStorageServiceTest {

    private static final String VALID_KEY = Base64.getEncoder().encodeToString(
            "0123456789ABCDEF0123456789ABCDEF".getBytes(StandardCharsets.UTF_8)
    );

    private static final byte[] PDF_BYTES =
            "%PDF-1.4\nR-Buffer identity test\n%%EOF".getBytes(StandardCharsets.UTF_8);

    @TempDir
    Path temporaryDirectory;

    private IdentityDocumentStorageService storageService;

    @BeforeEach
    void setUp() {
        storageService = new IdentityDocumentStorageService();

        ReflectionTestUtils.setField(
                storageService,
                "uploadDirectory",
                temporaryDirectory.toString()
        );

        ReflectionTestUtils.setField(
                storageService,
                "encryptionKey",
                VALID_KEY
        );
    }

    @Test
    void startupValidationAcceptsValidEncryptionKey() {
        assertDoesNotThrow(storageService::afterPropertiesSet);
    }

    @Test
    void startupValidationRejectsMissingEncryptionKey() {
        ReflectionTestUtils.setField(
                storageService,
                "encryptionKey",
                null
        );

        assertThrows(
                IllegalStateException.class,
                storageService::afterPropertiesSet
        );
    }

    @Test
    void startupValidationRejectsInvalidBase64EncryptionKey() {
        ReflectionTestUtils.setField(
                storageService,
                "encryptionKey",
                "not-valid-base64%%%"
        );

        assertThrows(
                IllegalStateException.class,
                storageService::afterPropertiesSet
        );
    }

    @Test
    void startupValidationRejectsEncryptionKeyWithWrongLength() {
        ReflectionTestUtils.setField(
                storageService,
                "encryptionKey",
                Base64.getEncoder().encodeToString("short-key".getBytes())
        );

        assertThrows(
                IllegalStateException.class,
                storageService::afterPropertiesSet
        );
    }

    @Test
    void storesIdentityDocumentEncryptedAndReadsOriginalBytes() throws Exception {
        storageService.afterPropertiesSet();

        MockMultipartFile upload = new MockMultipartFile(
                "file",
                "identity.pdf",
                "application/pdf",
                PDF_BYTES
        );

        IdentityDocumentStorageService.StoredFile stored =
                storageService.store(upload);

        Path storedPath = storageService.resolve(stored.filename());
        byte[] encryptedBytes = Files.readAllBytes(storedPath);

        assertTrue(new String(encryptedBytes, 0, 5).equals("RBUF1"));
        assertFalse(java.util.Arrays.equals(PDF_BYTES, encryptedBytes));
        assertArrayEquals(PDF_BYTES, storageService.read(stored.filename()));
        assertEquals("application/pdf", stored.contentType());
        assertEquals(PDF_BYTES.length, stored.size());
    }

    @Test
    void rejectsTamperedEncryptedDocument() throws Exception {
        storageService.afterPropertiesSet();

        MockMultipartFile upload = new MockMultipartFile(
                "file",
                "identity.pdf",
                "application/pdf",
                PDF_BYTES
        );

        IdentityDocumentStorageService.StoredFile stored =
                storageService.store(upload);

        Path storedPath = storageService.resolve(stored.filename());
        byte[] encryptedBytes = Files.readAllBytes(storedPath);
        encryptedBytes[encryptedBytes.length - 1] ^= 0x01;
        Files.write(storedPath, encryptedBytes);

        assertThrows(
                IOException.class,
                () -> storageService.read(stored.filename())
        );
    }

    @Test
    void readsLegacyPlaintextDocumentForExistingRecords() throws Exception {
        storageService.afterPropertiesSet();

        String filename = UUID.randomUUID() + ".pdf";
        Files.write(temporaryDirectory.resolve(filename), PDF_BYTES);

        assertArrayEquals(PDF_BYTES, storageService.read(filename));
    }

    @Test
    void rejectsUnsafeStoredFilename() {
        assertThrows(
                IllegalArgumentException.class,
                () -> storageService.resolve("../identity.pdf")
        );
    }
}
