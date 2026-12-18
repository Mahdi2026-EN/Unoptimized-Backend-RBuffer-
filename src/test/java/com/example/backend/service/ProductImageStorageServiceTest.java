package com.example.backend.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;

import static org.junit.jupiter.api.Assertions.*;

class ProductImageStorageServiceTest {

    @TempDir
    Path temporaryDirectory;

    private ProductImageStorageService storageService;

    @BeforeEach
    void setUp() {
        storageService = new ProductImageStorageService();
        ReflectionTestUtils.setField(
                storageService,
                "uploadDirectory",
                temporaryDirectory.toString()
        );
    }

    @Test
    void storesSupportedPngImage() throws Exception {
        BufferedImage image = new BufferedImage(
                1,
                1,
                BufferedImage.TYPE_INT_RGB
        );
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        byte[] pngBytes = output.toByteArray();

        MockMultipartFile upload = new MockMultipartFile(
                "file",
                "product.png",
                "image/png",
                pngBytes
        );

        String publicPath = storageService.store(upload);

        assertTrue(publicPath.startsWith("/uploads/products/"));
        assertTrue(publicPath.endsWith(".png"));

        Path storedFile = temporaryDirectory
                .resolve("products")
                .resolve(publicPath.substring(publicPath.lastIndexOf('/') + 1));

        assertArrayEquals(pngBytes, Files.readAllBytes(storedFile));
    }

    @Test
    void rejectsImageLargerThanFiveMegabytes() {
        byte[] oversizedBytes = new byte[5 * 1024 * 1024 + 1];
        oversizedBytes[0] = (byte) 0x89;
        oversizedBytes[1] = 0x50;
        oversizedBytes[2] = 0x4E;
        oversizedBytes[3] = 0x47;

        MockMultipartFile upload = new MockMultipartFile(
                "file",
                "large.png",
                "image/png",
                oversizedBytes
        );

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> storageService.store(upload)
        );

        assertTrue(exception.getMessage().contains("5 MB"));
    }

    @Test
    void rejectsUnsupportedContentType() {
        MockMultipartFile upload = new MockMultipartFile(
                "file",
                "document.txt",
                "text/plain",
                "not an image".getBytes(StandardCharsets.UTF_8)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> storageService.store(upload)
        );
    }
}
