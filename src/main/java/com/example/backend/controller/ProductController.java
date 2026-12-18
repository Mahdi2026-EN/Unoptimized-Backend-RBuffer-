
package com.example.backend.controller;

import com.example.backend.dto.ProductRequest;
import com.example.backend.dto.ProductResponse;
import com.example.backend.entity.Product;
import com.example.backend.service.ProductService;
import com.example.backend.service.UserService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/products")
public class ProductController {

    private final ProductService productService;
    private final UserService userService;

    public ProductController(
            ProductService productService,
            UserService userService) {
        this.productService = productService;
        this.userService = userService;
    }

    // Public: featured products only.
    @GetMapping
    public List<ProductResponse> getPublicPreviewProducts() {
        return productService.getFeaturedProducts()
                .stream()
                .map(ProductResponse::from)
                .toList();
    }

    // Public: featured products only.
    @GetMapping("/featured")
    public List<ProductResponse> getFeaturedProducts() {
        return productService.getFeaturedProducts()
                .stream()
                .map(ProductResponse::from)
                .toList();
    }

    // Approved customers only: products in a category.
    @GetMapping("/category/{categoryId}")
    public List<ProductResponse> getProductsByCategory(
            @PathVariable Long categoryId,
            @RequestParam String email) {

        userService.requireApprovedCustomer(email);

        return productService.getProductsByCategory(categoryId)
                .stream()
                .map(ProductResponse::from)
                .toList();
    }

    // Admin: every product, including unavailable ones.
    @GetMapping("/admin")
    public List<ProductResponse> getAllProducts() {
        return productService.getAllProducts()
                .stream()
                .map(ProductResponse::from)
                .toList();
    }

    // Public: featured and available products only.
    @GetMapping("/{id}")
    public ProductResponse getProductById(@PathVariable Long id) {
        return ProductResponse.from(
                productService.getPublicPreviewProductById(id)
        );
    }

    @PostMapping
    public ResponseEntity<ProductResponse> createProduct(
            @RequestBody ProductRequest request) {

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ProductResponse.from(
                        productService.createProduct(request)
                ));
    }

    @PutMapping("/{id}")
    public ProductResponse updateProduct(
            @PathVariable Long id,
            @RequestBody ProductRequest request) {

        return ProductResponse.from(
                productService.updateProduct(id, request)
        );
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteProduct(@PathVariable Long id) {
        productService.deleteProduct(id);
        return ResponseEntity.noContent().build();
    }
}
