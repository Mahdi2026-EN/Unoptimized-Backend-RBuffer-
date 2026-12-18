
package com.example.backend.service;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Iterator;
import java.util.EnumSet;
import java.util.Locale;
import java.util.UUID;

@Service
public class IdentityDocumentStorageService implements InitializingBean {

    private static final long MAX_FILE_SIZE = 10L * 1024 * 1024;

    private static final int NONCE_LENGTH = 12;

    private static final int GCM_TAG_LENGTH = 128;

    private static final long MAX_IMAGE_PIXELS = 20_000_000L;

    private static final int MAX_IMAGE_DIMENSION = 10_000;

    private static final byte[] FILE_HEADER = {
            'R', 'B', 'U', 'F', '1'
    };

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    @Value("${app.identity.upload.dir:private-uploads/identity}")
    private String uploadDirectory;

    @Value("${app.identity.encryption.key}")
    private String encryptionKey;

    private SecretKeySpec secretKey;

    /** Validate encryption configuration before the application starts. */
    @Override
    public void afterPropertiesSet() {
        if (encryptionKey == null || encryptionKey.isBlank()) {
            throw new IllegalStateException(
                    "Identity encryption key must be configured."
            );
        }

        try {
            byte[] keyBytes = Base64.getDecoder().decode(encryptionKey);

            if (keyBytes.length != 32) {
                throw new IllegalStateException(
                        "Identity encryption key must contain exactly 32 bytes."
                );
            }

            this.secretKey = new SecretKeySpec(keyBytes, "AES");

        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(
                    "Identity encryption key must be valid Base64.",
                    exception
            );
        }
    }

    /**
     * Validates and encrypts an uploaded identity document.
     */
    public StoredFile store(MultipartFile file) throws IOException {

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException(
                    "Please select an identity document."
            );
        }

        if (file.getSize() > MAX_FILE_SIZE) {
            throw new IllegalArgumentException(
                    "Document size must not exceed 10 MB."
            );
        }

        String contentType = file.getContentType();

        if (contentType == null) {
            throw new IllegalArgumentException(
                    "Unable to determine document type."
            );
        }

        contentType = contentType.toLowerCase(Locale.ROOT);

        byte[] bytes = file.getBytes();

        String extension = validateFile(bytes, contentType);

        Path directory = Paths.get(uploadDirectory)
                .toAbsolutePath()
                .normalize();

        Files.createDirectories(directory);
        restrictPermissions(
                directory,
                EnumSet.of(
                        PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE,
                        PosixFilePermission.OWNER_EXECUTE
                )
        );

        // Original files are stored using random encrypted filenames.
        String filename = UUID.randomUUID() + ".enc";

        Path destination = directory.resolve(filename).normalize();

        if (!destination.startsWith(directory)) {
            throw new IOException("Invalid document destination.");
        }

        byte[] encryptedBytes = encrypt(bytes);

        Files.write(
                destination,
                encryptedBytes,
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE
        );

        try {
            restrictPermissions(
                    destination,
                    EnumSet.of(
                            PosixFilePermission.OWNER_READ,
                            PosixFilePermission.OWNER_WRITE
                    )
            );
        } catch (IOException exception) {
            Files.deleteIfExists(destination);
            throw exception;
        }

        return new StoredFile(
                filename,
                contentType,
                bytes.length
        );
    }

    /**
     * Reads a document and decrypts it when it uses the encrypted format.
     * Older documents are returned unchanged for backward compatibility.
     */
    public byte[] read(String storedFilename) throws IOException {

        Path file = resolve(storedFilename);

        long storedSize = Files.size(file);
        long maximumStoredSize = MAX_FILE_SIZE
                + FILE_HEADER.length
                + NONCE_LENGTH
                + (GCM_TAG_LENGTH / 8);

        if (storedSize > maximumStoredSize) {
            throw new IOException("Stored identity document exceeds the allowed size.");
        }

        byte[] storedBytes = Files.readAllBytes(file);

        if (!isEncryptedFormat(storedBytes)) {
            // Legacy document uploaded before encryption was enabled.
            return storedBytes;
        }

        return decrypt(storedBytes);
    }

    /**
     * Encrypts document bytes using AES-256-GCM.
     */
    private byte[] encrypt(byte[] plainBytes) throws IOException {

        try {
            byte[] nonce = new byte[NONCE_LENGTH];

            SECURE_RANDOM.nextBytes(nonce);

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");

            cipher.init(
                    Cipher.ENCRYPT_MODE,
                    getSecretKey(),
                    new GCMParameterSpec(GCM_TAG_LENGTH, nonce)
            );

            byte[] encryptedContent = cipher.doFinal(plainBytes);

            byte[] result = new byte[
                    FILE_HEADER.length
                            + NONCE_LENGTH
                            + encryptedContent.length
                    ];

            System.arraycopy(
                    FILE_HEADER,
                    0,
                    result,
                    0,
                    FILE_HEADER.length
            );

            System.arraycopy(
                    nonce,
                    0,
                    result,
                    FILE_HEADER.length,
                    NONCE_LENGTH
            );

            System.arraycopy(
                    encryptedContent,
                    0,
                    result,
                    FILE_HEADER.length + NONCE_LENGTH,
                    encryptedContent.length
            );

            return result;

        } catch (GeneralSecurityException e) {

            throw new IOException(
                    "Could not encrypt identity document.",
                    e
            );
        }
    }

    /**
     * Decrypts an AES-256-GCM encrypted document.
     */
    private byte[] decrypt(byte[] encryptedBytes) throws IOException {

        int minimumLength = FILE_HEADER.length
                + NONCE_LENGTH
                + (GCM_TAG_LENGTH / 8);

        if (encryptedBytes.length < minimumLength) {
            throw new IOException(
                    "Encrypted document is incomplete."
            );
        }

        try {
            byte[] nonce = Arrays.copyOfRange(
                    encryptedBytes,
                    FILE_HEADER.length,
                    FILE_HEADER.length + NONCE_LENGTH
            );

            byte[] encryptedContent = Arrays.copyOfRange(
                    encryptedBytes,
                    FILE_HEADER.length + NONCE_LENGTH,
                    encryptedBytes.length
            );

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");

            cipher.init(
                    Cipher.DECRYPT_MODE,
                    getSecretKey(),
                    new GCMParameterSpec(GCM_TAG_LENGTH, nonce)
            );

            return cipher.doFinal(encryptedContent);

        } catch (GeneralSecurityException e) {

            throw new IOException(
                    "Could not decrypt identity document. "
                            + "Check the encryption key and file integrity.",
                    e
            );
        }
    }

    /**
     * Loads the AES-256 encryption key from application configuration.
     */
    private SecretKeySpec getSecretKey() {
        if (secretKey == null) {
            throw new IllegalStateException(
                    "Identity encryption key has not been initialized."
            );
        }

        return secretKey;
    }

    /**
     * Checks whether a stored file uses the RBUF1 encrypted format.
     */
    private boolean isEncryptedFormat(byte[] bytes) {

        if (bytes.length < FILE_HEADER.length) {
            return false;
        }

        for (int i = 0; i < FILE_HEADER.length; i++) {

            if (bytes[i] != FILE_HEADER[i]) {
                return false;
            }
        }

        return true;
    }

    /**
     * Validates the uploaded document type and its file signature.
     */
    private String validateFile(byte[] bytes, String contentType)
            throws IOException {

        if ("image/jpeg".equals(contentType)) {

            if (bytes.length < 3
                    || (bytes[0] & 0xFF) != 0xFF
                    || (bytes[1] & 0xFF) != 0xD8
                    || (bytes[2] & 0xFF) != 0xFF) {

                throw new IllegalArgumentException(
                        "Invalid JPEG image."
                );
            }

            validateImage(bytes);

            return ".jpg";
        }

        if ("image/png".equals(contentType)) {

            byte[] signature = {
                    (byte) 0x89,
                    0x50,
                    0x4E,
                    0x47,
                    0x0D,
                    0x0A,
                    0x1A,
                    0x0A
            };

            if (bytes.length < signature.length) {
                throw new IllegalArgumentException(
                        "Invalid PNG image."
                );
            }

            for (int i = 0; i < signature.length; i++) {

                if (bytes[i] != signature[i]) {
                    throw new IllegalArgumentException(
                            "Invalid PNG image."
                    );
                }
            }

            validateImage(bytes);

            return ".png";
        }

        if ("application/pdf".equals(contentType)) {

            if (bytes.length < 5
                    || bytes[0] != '%'
                    || bytes[1] != 'P'
                    || bytes[2] != 'D'
                    || bytes[3] != 'F'
                    || bytes[4] != '-') {

                throw new IllegalArgumentException(
                        "Invalid PDF document."
                );
            }

            return ".pdf";
        }

        throw new IllegalArgumentException(
                "Only JPEG, PNG, and PDF documents are allowed."
        );
    }

    /**
     * Validates image dimensions before decoding the image.
     * This helps protect against images designed to consume excessive memory.
     */
    private void validateImage(byte[] bytes) throws IOException {

        try (ImageInputStream input = ImageIO.createImageInputStream(
                new ByteArrayInputStream(bytes))) {

            if (input == null) {
                throw new IllegalArgumentException(
                        "Unable to read the uploaded image."
                );
            }

            Iterator<ImageReader> readers =
                    ImageIO.getImageReaders(input);

            if (!readers.hasNext()) {
                throw new IllegalArgumentException(
                        "The uploaded file is not a supported image."
                );
            }

            ImageReader reader = readers.next();

            try {
                reader.setInput(input, true, true);

                // Read dimensions before decoding the image.
                int width = reader.getWidth(0);

                int height = reader.getHeight(0);

                if (width <= 0 || height <= 0) {
                    throw new IllegalArgumentException(
                            "Invalid image dimensions."
                    );
                }

                if (width > MAX_IMAGE_DIMENSION
                        || height > MAX_IMAGE_DIMENSION) {

                    throw new IllegalArgumentException(
                            "Image dimensions exceed the allowed limit."
                    );
                }

                long pixels = (long) width * height;

                if (pixels > MAX_IMAGE_PIXELS) {
                    throw new IllegalArgumentException(
                            "Image contains too many pixels."
                    );
                }

                // Decode only after dimensions pass validation.
                BufferedImage image = reader.read(0);

                if (image == null
                        || image.getWidth() != width
                        || image.getHeight() != height) {

                    throw new IllegalArgumentException(
                            "The uploaded image could not be decoded correctly."
                    );
                }

                image.flush();

            } catch (IllegalArgumentException e) {

                throw e;

            } catch (IOException | RuntimeException e) {

                throw new IllegalArgumentException(
                        "The uploaded image is invalid or corrupted.",
                        e
                );

            } finally {
                reader.dispose();
            }
        }
    }

    /**
     * Restricts private storage permissions on POSIX filesystems.
     * Windows filesystems use their configured ACL permissions.
     */
    private void restrictPermissions(
            Path path,
            java.util.Set<PosixFilePermission> permissions
    ) throws IOException {
        try {
            Files.setPosixFilePermissions(path, permissions);
        } catch (UnsupportedOperationException ignored) {
            // POSIX permissions are not available on this filesystem.
        }
    }

    /**
     * Resolves a stored document filename safely.
     */
    public Path resolve(String storedFilename) throws IOException {

        if (storedFilename == null
                || !storedFilename.matches(
                "[a-fA-F0-9-]{36}\\.(jpg|png|pdf|enc)"
        )) {

            throw new IllegalArgumentException(
                    "Invalid document filename."
            );
        }

        Path directory = Paths.get(uploadDirectory)
                .toAbsolutePath()
                .normalize();

        Path file = directory.resolve(storedFilename).normalize();

        if (!file.startsWith(directory)
                || !Files.isRegularFile(file)) {

            throw new IOException("Document not found.");
        }

        return file;
    }

    /**
     * Deletes a stored identity document.
     */
    public void delete(String storedFilename) throws IOException {

        Files.deleteIfExists(resolve(storedFilename));
    }

    /**
     * Information returned after successfully storing a document.
     */
    public record StoredFile(
            String filename,
            String contentType,
            long size
    ) {
    }
}
