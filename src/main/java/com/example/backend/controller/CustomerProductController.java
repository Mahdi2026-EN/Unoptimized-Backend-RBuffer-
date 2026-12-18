
package com.example.backend.controller;

import com.example.backend.dto.ProductResponse;
import com.example.backend.entity.Product;
import com.example.backend.service.ProductService;
import com.example.backend.service.UserService;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/customer/products")
public class CustomerProductController {

    private final ProductService productService;
    private final UserService userService;

    public CustomerProductController(
            ProductService productService,
            UserService userService) {
        this.productService = productService;
        this.userService = userService;
    }

    // Only approved customers can access the full customer catalogue.
    @GetMapping
    public List<ProductResponse> getCustomerProducts(
            @RequestParam String email) {

        userService.requireApprovedCustomer(email);

        List<Product> products = productService.getAvailableProducts();

        return products.stream()
                .map(ProductResponse::from)
                .toList();
    }
}
