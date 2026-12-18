
package com.example.backend.controller;

import com.example.backend.dto.ProductRequest;
import com.example.backend.entity.Category;
import com.example.backend.entity.PaymentCurrency;
import com.example.backend.entity.Product;
import com.example.backend.entity.Role;
import com.example.backend.entity.User;
import com.example.backend.entity.UserStatus;
import com.example.backend.repository.CategoryRepository;
import com.example.backend.repository.ProductRepository;
import com.example.backend.repository.UserRepository;
import com.example.backend.security.JwtService;


import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:product_controller_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1")
@Transactional
class ProductControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    // TEST DATA HELPERS

    private User createUser(Role role, UserStatus status) {
        User user = new User();

        user.setFullName("Product Controller Test");
        user.setEmail("product-" + UUID.randomUUID() + "@example.com");
        user.setPhone("+93700123456");
        user.setPassword(passwordEncoder.encode("TestPassword123!"));
        user.setRole(role);
        user.setStatus(status);

        return userRepository.saveAndFlush(user);
    }

    private String tokenFor(User user) {
        return jwtService.generateToken(
                user.getId(),
                user.getEmail(),
                user.getRole().name()
        );
    }

    private Category createCategory() {
        Category category = new Category();

        category.setName(Map.of(
                "en", "Test Category",
                "fa", "Ã˜Â¯Ã˜Â³Ã˜ÂªÃ™â€¡ Ã˜Â¢Ã˜Â²Ã™â€¦Ã˜Â§Ã›Å’Ã˜Â´Ã›Å’",
                "ps", "Ã˜Â§Ã˜Â²Ã™â€¦Ã˜Â§Ã›Å’ÃšÅ¡Ã˜ÂªÃ™Å  ÃšÂ©Ã™Â¼ÃšÂ«Ã™Ë†Ã˜Â±Ã™Å "
        ));

        category.setDescription(Map.of(
                "en", "Test category description",
                "fa", "Ã˜ÂªÃ™Ë†Ã˜Â¶Ã›Å’Ã˜Â­Ã˜Â§Ã˜Âª Ã˜Â¯Ã˜Â³Ã˜ÂªÃ™â€¡ Ã˜Â¢Ã˜Â²Ã™â€¦Ã˜Â§Ã›Å’Ã˜Â´Ã›Å’",
                "ps", "Ã˜Â¯ Ã˜Â§Ã˜Â²Ã™â€¦Ã˜Â§Ã›Å’ÃšÅ¡Ã˜ÂªÃ™Å  ÃšÂ©Ã™Â¼ÃšÂ«Ã™Ë†Ã˜Â±Ã› Ã˜ÂªÃ˜Â´Ã˜Â±Ã›Å’Ã˜Â­"
        ));

        category.setActive(true);

        return categoryRepository.saveAndFlush(category);
    }

    private Product createProduct(
            Category category,
            boolean available,
            boolean featured) {

        Product product = new Product();

        product.setName(Map.of(
                "en", "Test Product",
                "fa", "Ã™â€¦Ã˜Â­Ã˜ÂµÃ™Ë†Ã™â€ž Ã˜Â¢Ã˜Â²Ã™â€¦Ã˜Â§Ã›Å’Ã˜Â´Ã›Å’",
                "ps", "Ã˜Â§Ã˜Â²Ã™â€¦Ã˜Â§Ã›Å’ÃšÅ¡Ã˜ÂªÃ™Å  Ã™â€¦Ã˜Â­Ã˜ÂµÃ™Ë†Ã™â€ž"
        ));

        product.setDescription(Map.of(
                "en", "Test product description",
                "fa", "Ã˜ÂªÃ™Ë†Ã˜Â¶Ã›Å’Ã˜Â­Ã˜Â§Ã˜Âª Ã™â€¦Ã˜Â­Ã˜ÂµÃ™Ë†Ã™â€ž Ã˜Â¢Ã˜Â²Ã™â€¦Ã˜Â§Ã›Å’Ã˜Â´Ã›Å’",
                "ps", "Ã˜Â¯ Ã˜Â§Ã˜Â²Ã™â€¦Ã˜Â§Ã›Å’ÃšÅ¡Ã˜ÂªÃ™Å  Ã™â€¦Ã˜Â­Ã˜ÂµÃ™Ë†Ã™â€ž Ã˜ÂªÃ˜Â´Ã˜Â±Ã›Å’Ã˜Â­"
        ));

        product.setCategory(category);
        product.setPrice(new BigDecimal("25.00"));
        product.setCurrency(PaymentCurrency.AFN);
        product.setAvailable(available);
        product.setStock(10);
        product.setFeatured(featured);

        return productRepository.saveAndFlush(product);
    }

    private ProductRequest validProductRequest(Long categoryId) {
        return new ProductRequest(
                Map.of(
                        "en", "New Test Product",
                        "fa", "Ã™â€¦Ã˜Â­Ã˜ÂµÃ™Ë†Ã™â€ž Ã˜Â¬Ã˜Â¯Ã›Å’Ã˜Â¯ Ã˜Â¢Ã˜Â²Ã™â€¦Ã˜Â§Ã›Å’Ã˜Â´Ã›Å’",
                        "ps", "Ã™â€ Ã™Ë†Ã›Å’ Ã˜Â§Ã˜Â²Ã™â€¦Ã˜Â§Ã›Å’ÃšÅ¡Ã˜ÂªÃ™Å  Ã™â€¦Ã˜Â­Ã˜ÂµÃ™Ë†Ã™â€ž"
                ),
                Map.of(
                        "en", "New product description",
                        "fa", "Ã˜ÂªÃ™Ë†Ã˜Â¶Ã›Å’Ã˜Â­Ã˜Â§Ã˜Âª Ã™â€¦Ã˜Â­Ã˜ÂµÃ™Ë†Ã™â€ž Ã˜Â¬Ã˜Â¯Ã›Å’Ã˜Â¯",
                        "ps", "Ã˜Â¯ Ã™â€ Ã™Ë†Ã™Å  Ã™â€¦Ã˜Â­Ã˜ÂµÃ™Ë†Ã™â€ž Ã˜ÂªÃ˜Â´Ã˜Â±Ã›Å’Ã˜Â­"
                ),
                categoryId,
                new BigDecimal("50.00"),
                "test-image.png",
                true,
                15,
                true,
                PaymentCurrency.AFN
        );
    }

    private String json(ProductRequest request) throws Exception {
        return objectMapper.writeValueAsString(request);
    }

    // PUBLIC PRODUCT PREVIEW TESTS

    @Test
    void publicProductListShouldReturnOnlyFeaturedAvailableProducts()
            throws Exception {

        Category category = createCategory();

        Product featured = createProduct(category, true, true);
        createProduct(category, true, false);
        createProduct(category, false, true);

        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id")
                        .value(String.valueOf(featured.getId())))
                .andExpect(jsonPath("$[0].featured").value(true))
                .andExpect(jsonPath("$[0].available").value(true));
    }

    @Test
    void featuredEndpointShouldReturnOnlyFeaturedAvailableProducts()
            throws Exception {

        Category category = createCategory();

        Product featured = createProduct(category, true, true);
        createProduct(category, true, false);
        createProduct(category, false, true);

        mockMvc.perform(get("/api/products/featured"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id")
                        .value(String.valueOf(featured.getId())));
    }

    @Test
    void publicProductDetailsShouldReturnFeaturedAvailableProduct()
            throws Exception {

        Category category = createCategory();
        Product product = createProduct(category, true, true);

        mockMvc.perform(get("/api/products/" + product.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id")
                        .value(String.valueOf(product.getId())));
    }

    @Test
    void publicProductDetailsShouldHideNonFeaturedProduct()
            throws Exception {

        Category category = createCategory();
        Product product = createProduct(category, true, false);

        mockMvc.perform(get("/api/products/" + product.getId()))
                .andExpect(status().isNotFound());
    }

    @Test
    void publicProductDetailsShouldHideUnavailableProduct()
            throws Exception {

        Category category = createCategory();
        Product product = createProduct(category, false, true);

        mockMvc.perform(get("/api/products/" + product.getId()))
                .andExpect(status().isNotFound());
    }

    // APPROVED CUSTOMER ACCESS TESTS

    @Test
    void approvedCustomerShouldAccessCustomerProductCatalogue()
            throws Exception {

        User customer = createUser(Role.USER, UserStatus.APPROVED);

        Category category = createCategory();
        Product product = createProduct(category, true, false);

        mockMvc.perform(get("/api/customer/products")
                        .header("Authorization", "Bearer " + tokenFor(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id")
                        .value(String.valueOf(product.getId())));
    }

    @Test
    void pendingCustomerShouldNotAccessCustomerProductCatalogue()
            throws Exception {

        User customer = createUser(Role.USER, UserStatus.PENDING);

        mockMvc.perform(get("/api/customer/products")
                        .header("Authorization", "Bearer " + tokenFor(customer)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void rejectedCustomerShouldNotAccessCustomerProductCatalogue()
            throws Exception {

        User customer = createUser(Role.USER, UserStatus.REJECTED);

        mockMvc.perform(get("/api/customer/products")
                        .header("Authorization", "Bearer " + tokenFor(customer)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void suspendedCustomerShouldNotAccessCustomerProductCatalogue()
            throws Exception {

        User customer = createUser(Role.USER, UserStatus.SUSPENDED);

        mockMvc.perform(get("/api/customer/products")
                        .header("Authorization", "Bearer " + tokenFor(customer)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void customerCatalogueShouldRejectUnauthenticatedRequest()
            throws Exception {

        mockMvc.perform(get("/api/customer/products"))
                .andExpect(status().isUnauthorized());
    }

    // CATEGORY PRODUCT ACCESS TESTS

    @Test
    void approvedCustomerShouldAccessCategoryProducts()
            throws Exception {

        User customer = createUser(Role.USER, UserStatus.APPROVED);

        Category category = createCategory();
        Product product = createProduct(category, true, false);

        mockMvc.perform(get("/api/products/category/" + category.getId())
                        .header("Authorization", "Bearer " + tokenFor(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id")
                        .value(String.valueOf(product.getId())));
    }

    @Test
    void pendingCustomerShouldNotAccessCategoryProducts()
            throws Exception {

        User customer = createUser(Role.USER, UserStatus.PENDING);
        Category category = createCategory();

        mockMvc.perform(get("/api/products/category/" + category.getId())
                        .header("Authorization", "Bearer " + tokenFor(customer)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void categoryProductsShouldRejectUnauthenticatedRequest()
            throws Exception {

        mockMvc.perform(get("/api/products/category/1"))
                .andExpect(status().isUnauthorized());
    }

    // ADMIN PRODUCT ACCESS TESTS

    @Test
    void adminShouldAccessAllProducts()
            throws Exception {

        User admin = createUser(Role.ADMIN, UserStatus.APPROVED);

        Category category = createCategory();

        createProduct(category, true, true);
        createProduct(category, true, false);
        createProduct(category, false, false);

        mockMvc.perform(get("/api/products/admin")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void customerShouldNotAccessAdminProductList()
            throws Exception {

        User customer = createUser(Role.USER, UserStatus.APPROVED);

        mockMvc.perform(get("/api/products/admin")
                        .header("Authorization", "Bearer " + tokenFor(customer)))
                .andExpect(status().isForbidden());
    }

    @Test
    void unauthenticatedUserShouldNotAccessAdminProductList()
            throws Exception {

        mockMvc.perform(get("/api/products/admin"))
                .andExpect(status().isUnauthorized());
    }

    // PRODUCT CREATION PERMISSION TESTS

    @Test
    void adminShouldCreateProduct()
            throws Exception {

        User admin = createUser(Role.ADMIN, UserStatus.APPROVED);
        Category category = createCategory();

        ProductRequest request = validProductRequest(category.getId());

        mockMvc.perform(post("/api/products")
                        .header("Authorization", "Bearer " + tokenFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name.en").value("New Test Product"))
                .andExpect(jsonPath("$.currency").value("AFN"));
    }

    @Test
    void customerShouldNotCreateProduct()
            throws Exception {

        User customer = createUser(Role.USER, UserStatus.APPROVED);
        Category category = createCategory();

        mockMvc.perform(post("/api/products")
                        .header("Authorization", "Bearer " + tokenFor(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(validProductRequest(category.getId()))))
                .andExpect(status().isForbidden());
    }

    @Test
    void unauthenticatedUserShouldNotCreateProduct()
            throws Exception {

        Category category = createCategory();

        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(validProductRequest(category.getId()))))
                .andExpect(status().isUnauthorized());
    }

    // PRODUCT UPDATE PERMISSION TESTS

    @Test
    void adminShouldUpdateProduct()
            throws Exception {

        User admin = createUser(Role.ADMIN, UserStatus.APPROVED);

        Category category = createCategory();
        Product product = createProduct(category, true, true);

        mockMvc.perform(put("/api/products/" + product.getId())
                        .header("Authorization", "Bearer " + tokenFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(validProductRequest(category.getId()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name.en").value("New Test Product"));
    }

    @Test
    void customerShouldNotUpdateProduct()
            throws Exception {

        User customer = createUser(Role.USER, UserStatus.APPROVED);

        Category category = createCategory();
        Product product = createProduct(category, true, true);

        mockMvc.perform(put("/api/products/" + product.getId())
                        .header("Authorization", "Bearer " + tokenFor(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(validProductRequest(category.getId()))))
                .andExpect(status().isForbidden());
    }

    // PRODUCT DELETION PERMISSION TESTS

    @Test
    void adminShouldDeleteProduct()
            throws Exception {

        User admin = createUser(Role.ADMIN, UserStatus.APPROVED);

        Category category = createCategory();
        Product product = createProduct(category, true, true);

        mockMvc.perform(delete("/api/products/" + product.getId())
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isNoContent());
    }

    @Test
    void customerShouldNotDeleteProduct()
            throws Exception {

        User customer = createUser(Role.USER, UserStatus.APPROVED);

        Category category = createCategory();
        Product product = createProduct(category, true, true);

        mockMvc.perform(delete("/api/products/" + product.getId())
                        .header("Authorization", "Bearer " + tokenFor(customer)))
                .andExpect(status().isForbidden());
    }
}
