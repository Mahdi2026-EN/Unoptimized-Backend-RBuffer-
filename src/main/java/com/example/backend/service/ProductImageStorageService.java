
package com.example.backend.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class ProductImageStorageService {

    private static final long MAX_FILE_SIZE = 5L * 1024 * 1024;

    private static final Set<String> ALLOWED_TYPES =
            Set.of("image/jpeg", "image/png", "image/webp");

    @Value("${app.upload.dir:uploads}")
    private String uploadDirectory;

    public String store(MultipartFile file) throws IOException {

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Please select an image.");
        }

        if (file.getSize() > MAX_FILE_SIZE) {
            throw new IllegalArgumentException(
                    "Image size must not exceed 5 MB."
            );
        }

        String contentType = file.getContentType();

        if (contentType == null ||
                !ALLOWED_TYPES.contains(contentType.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException(
                    "Only JPEG, PNG, and WebP images are allowed."
            );
        }

        byte[] bytes = file.getBytes();

        String extension = validateImage(bytes, contentType);

        Path directory = Paths.get(uploadDirectory, "products")
                .toAbsolutePath()
                .normalize();

        Files.createDirectories(directory);

        String filename = UUID.randomUUID() + extension;

        Path destination = directory.resolve(filename).normalize();

        if (!destination.startsWith(directory)) {
            throw new IOException("Invalid image destination.");
        }

        Files.write(
                destination,
                bytes,
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE
        );

        return "/uploads/products/" + filename;
    }

    private String validateImage(byte[] bytes, String contentType)
            throws IOException {

        String type = contentType.toLowerCase(Locale.ROOT);

        if (type.equals("image/jpeg")) {
            if (bytes.length < 3 ||
                    (bytes[0] & 0xFF) != 0xFF ||
                    (bytes[1] & 0xFF) != 0xD8 ||
                    (bytes[2] & 0xFF) != 0xFF) {
                throw new IllegalArgumentException("Invalid JPEG image.");
            }
            return ".jpg";
        }

        if (type.equals("image/png")) {
            if (bytes.length < 8 ||
                    (bytes[0] & 0xFF) != 0x89 ||
                    bytes[1] != 0x50 ||
                    bytes[2] != 0x4E ||
                    bytes[3] != 0x47) {
                throw new IllegalArgumentException("Invalid PNG image.");
            }
            return ".png";
        }

        if (type.equals("image/webp")) {
            if (bytes.length < 12 ||
                    !new String(bytes, 0, 4).equals("RIFF") ||
                    !new String(bytes, 8, 4).equals("WEBP")) {
                throw new IllegalArgumentException("Invalid WebP image.");
            }
            return ".webp";
        }

        throw new IllegalArgumentException("Unsupported image format.");
    }
}
