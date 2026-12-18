
package com.example.backend.controller;

import com.example.backend.dto.ProductResponse;
import com.example.backend.entity.Product;
import com.example.backend.repository.ProductRepository;
import com.example.backend.service.ProductImageStorageService;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;

@RestController
@RequestMapping("/api/admin/products")
public class AdminProductImageController {

    private final ProductRepository productRepository;
    private final ProductImageStorageService imageStorageService;

    public AdminProductImageController(
            ProductRepository productRepository,
            ProductImageStorageService imageStorageService
    ) {
        this.productRepository = productRepository;
        this.imageStorageService = imageStorageService;
    }

    @PostMapping(
            value = "/{id}/image",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ProductResponse uploadProductImage(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file
    ) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Product not found."
                ));

        try {
            String imagePath = imageStorageService.store(file);

            product.setImage(imagePath);

            Product savedProduct = productRepository.save(product);

            return ProductResponse.from(savedProduct);

        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    exception.getMessage()
            );
        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to store the product image."
            );
        }
    }
}
