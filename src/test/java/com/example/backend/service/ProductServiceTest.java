
package com.example.backend.service;

import com.example.backend.dto.ProductRequest;
import com.example.backend.entity.Category;
import com.example.backend.entity.PaymentCurrency;
import com.example.backend.entity.Product;
import com.example.backend.exception.ApiException;
import com.example.backend.repository.CategoryRepository;
import com.example.backend.repository.ProductRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @InjectMocks
    private ProductService productService;

    private Category category;

    @BeforeEach
    void setUp() {
        category = new Category();
        category.setId(1L);
    }

    // -------------------------------------------------
    // PRODUCT RETRIEVAL TESTS
    // -------------------------------------------------

    @Test
    void getAvailableProductsReturnsAvailableProducts() {

        List<Product> products = List.of(
                createProduct(1L),
                createProduct(2L));

        when(productRepository.findByAvailableTrueOrderByCreatedAtDesc())
                .thenReturn(products);

        List<Product> result = productService.getAvailableProducts();

        assertEquals(2, result.size());

        verify(productRepository)
                .findByAvailableTrueOrderByCreatedAtDesc();
    }

    @Test
    void getAvailableProductsReturnsEmptyList() {

        when(productRepository.findByAvailableTrueOrderByCreatedAtDesc())
                .thenReturn(List.of());

        List<Product> result = productService.getAvailableProducts();

        assertTrue(result.isEmpty());
    }

    @Test
    void getAllProductsReturnsAllProducts() {

        List<Product> products = List.of(
                createProduct(1L),
                createProduct(2L),
                createProduct(3L));

        when(productRepository.findAllByOrderByCreatedAtDesc())
                .thenReturn(products);

        List<Product> result = productService.getAllProducts();

        assertEquals(3, result.size());

        verify(productRepository).findAllByOrderByCreatedAtDesc();
    }

    @Test
    void getAllProductsReturnsEmptyList() {

        when(productRepository.findAllByOrderByCreatedAtDesc())
                .thenReturn(List.of());

        assertTrue(productService.getAllProducts().isEmpty());
    }

    @Test
    void getProductByIdReturnsExistingProduct() {

        Product product = createProduct(1L);

        when(productRepository.findById(1L))
                .thenReturn(Optional.of(product));

        Product result = productService.getProductById(1L);

        assertEquals(product, result);
    }

    @Test
    void getProductByIdThrowsWhenProductDoesNotExist() {

        when(productRepository.findById(99L))
                .thenReturn(Optional.empty());

        assertThrows(
                ApiException.class,
                () -> productService.getProductById(99L));
    }

    @Test
    void getFeaturedProductsReturnsFeaturedProducts() {

        List<Product> products = List.of(createProduct(1L));

        when(productRepository.findByAvailableTrueAndFeaturedTrue())
                .thenReturn(products);

        List<Product> result = productService.getFeaturedProducts();

        assertEquals(1, result.size());

        verify(productRepository).findByAvailableTrueAndFeaturedTrue();
    }

    @Test
    void getFeaturedProductsReturnsEmptyList() {

        when(productRepository.findByAvailableTrueAndFeaturedTrue())
                .thenReturn(List.of());

        assertTrue(productService.getFeaturedProducts().isEmpty());
    }

    @Test
    void getProductsByCategoryReturnsAvailableProducts() {

        List<Product> products = List.of(createProduct(1L));

        when(categoryRepository.existsById(1L))
                .thenReturn(true);

        when(productRepository.findByCategoryIdAndAvailableTrue(1L))
                .thenReturn(products);

        List<Product> result = productService.getProductsByCategory(1L);

        assertEquals(1, result.size());

        verify(productRepository)
                .findByCategoryIdAndAvailableTrue(1L);
    }

    @Test
    void getProductsByCategoryThrowsWhenCategoryDoesNotExist() {

        when(categoryRepository.existsById(99L))
                .thenReturn(false);

        assertThrows(
                ApiException.class,
                () -> productService.getProductsByCategory(99L));

        verify(productRepository, never())
                .findByCategoryIdAndAvailableTrue(any());
    }

    // -------------------------------------------------
    // PRODUCT CREATION TESTS
    // -------------------------------------------------

    @Test
    void createProductSavesValidProduct() {

        ProductRequest request = validRequest();

        when(categoryRepository.findById(1L))
                .thenReturn(Optional.of(category));

        when(productRepository.save(any(Product.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Product result = productService.createProduct(request);

        assertEquals(request.name(), result.getName());
        assertEquals(request.description(), result.getDescription());
        assertEquals(category, result.getCategory());
        assertEquals(new BigDecimal("25.00"), result.getPrice());
        assertEquals("image.png", result.getImage());
        assertTrue(result.getAvailable());
        assertEquals(10, result.getStock());
        assertTrue(result.getFeatured());
        assertEquals(PaymentCurrency.AFN, result.getCurrency());

        verify(productRepository).save(any(Product.class));
    }

    @Test
    void createProductSavesSelectedCurrency() {

        ProductRequest request = new ProductRequest(
                validTranslations(),
                validTranslations(),
                1L,
                new BigDecimal("25.00"),
                "image.png",
                true,
                10,
                true,
                PaymentCurrency.USD);

        when(categoryRepository.findById(1L))
                .thenReturn(Optional.of(category));

        when(productRepository.save(any(Product.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Product result = productService.createProduct(request);

        assertEquals(PaymentCurrency.USD, result.getCurrency());
    }

    @Test
    void createProductRejectsMissingCurrency() {

        ProductRequest request = new ProductRequest(
                validTranslations(),
                validTranslations(),
                1L,
                new BigDecimal("25.00"),
                "image.png",
                true,
                10,
                true,
                null);

        lenient().when(categoryRepository.findById(1L))
                .thenReturn(Optional.of(category));

        assertThrows(
                ApiException.class,
                () -> productService.createProduct(request));

        verify(productRepository, never()).save(any(Product.class));
    }

    @Test
    void createProductDefaultsAvailableToTrueWhenNull() {

        ProductRequest request = new ProductRequest(
                validTranslations(),
                validTranslations(),
                1L,
                new BigDecimal("25.00"),
                null,
                null,
                5,
                null,
                PaymentCurrency.AFN);

        when(categoryRepository.findById(1L))
                .thenReturn(Optional.of(category));

        when(productRepository.save(any(Product.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Product result = productService.createProduct(request);

        assertTrue(result.getAvailable());
        assertFalse(result.getFeatured());
    }

    @Test
    void createProductRejectsZeroPrice() {

        ProductRequest request = new ProductRequest(
                validTranslations(),
                validTranslations(),
                1L,
                BigDecimal.ZERO,
                null,
                true,
                0,
                false,
                PaymentCurrency.AFN);

        assertThrows(
                ApiException.class,
                () -> productService.createProduct(request));

        verify(productRepository, never()).save(any(Product.class));
    }

    @Test
    void createProductRejectsPriceWithMoreThanTwoDecimalPlaces() {

        ProductRequest request = new ProductRequest(
                validTranslations(),
                validTranslations(),
                1L,
                new BigDecimal("10.001"),
                null,
                true,
                1,
                false,
                PaymentCurrency.AFN);

        assertThrows(
                ApiException.class,
                () -> productService.createProduct(request));

        verify(productRepository, never()).save(any(Product.class));
    }

    @Test
    void createProductRejectsPriceBeyondDatabasePrecision() {

        ProductRequest request = new ProductRequest(
                validTranslations(),
                validTranslations(),
                1L,
                new BigDecimal("10000000000.00"),
                null,
                true,
                1,
                false,
                PaymentCurrency.AFN);

        assertThrows(
                ApiException.class,
                () -> productService.createProduct(request));

        verify(productRepository, never()).save(any(Product.class));
    }

    @Test
    void createProductRejectsMissingEnglishName() {

        ProductRequest request = new ProductRequest(
                Map.of("fa", "نام", "ps", "نوم"),
                validTranslations(),
                1L,
                BigDecimal.TEN,
                null,
                true,
                1,
                false,
                PaymentCurrency.AFN);

        assertThrows(
                ApiException.class,
                () -> productService.createProduct(request));

        verify(productRepository, never()).save(any());
    }

    @Test
    void createProductRejectsMissingDariName() {

        ProductRequest request = new ProductRequest(
                Map.of("en", "Name", "ps", "نوم"),
                validTranslations(),
                1L,
                BigDecimal.TEN,
                null,
                true,
                1,
                false,
                PaymentCurrency.AFN);

        assertThrows(
                ApiException.class,
                () -> productService.createProduct(request));
    }

    @Test
    void createProductRejectsMissingPashtoName() {

        ProductRequest request = new ProductRequest(
                Map.of("en", "Name", "fa", "نام"),
                validTranslations(),
                1L,
                BigDecimal.TEN,
                null,
                true,
                1,
                false,
                PaymentCurrency.AFN);

        assertThrows(
                ApiException.class,
                () -> productService.createProduct(request));
    }

    @Test
    void createProductRejectsBlankNameTranslation() {

        ProductRequest request = new ProductRequest(
                Map.of("en", " ", "fa", "نام", "ps", "نوم"),
                validTranslations(),
                1L,
                BigDecimal.TEN,
                null,
                true,
                1,
                false,
                PaymentCurrency.AFN);

        assertThrows(
                ApiException.class,
                () -> productService.createProduct(request));
    }

    @Test
    void createProductRejectsMissingDescriptionTranslation() {

        ProductRequest request = new ProductRequest(
                validTranslations(),
                Map.of("en", "Description", "fa", "توضیحات"),
                1L,
                BigDecimal.TEN,
                null,
                true,
                1,
                false,
                PaymentCurrency.AFN);

        assertThrows(
                ApiException.class,
                () -> productService.createProduct(request));
    }

    @Test
    void createProductRejectsNullNameTranslations() {

        ProductRequest request = new ProductRequest(
                null,
                validTranslations(),
                1L,
                BigDecimal.TEN,
                null,
                true,
                1,
                false,
                PaymentCurrency.AFN);

        assertThrows(
                ApiException.class,
                () -> productService.createProduct(request));
    }

    @Test
    void createProductRejectsNegativePrice() {

        ProductRequest request = new ProductRequest(
                validTranslations(),
                validTranslations(),
                1L,
                new BigDecimal("-1.00"),
                null,
                true,
                1,
                false,
                PaymentCurrency.AFN);

        assertThrows(
                ApiException.class,
                () -> productService.createProduct(request));
    }

    @Test
    void createProductRejectsNullPrice() {

        ProductRequest request = new ProductRequest(
                validTranslations(),
                validTranslations(),
                1L,
                null,
                null,
                true,
                1,
                false,
                PaymentCurrency.AFN);

        assertThrows(
                ApiException.class,
                () -> productService.createProduct(request));
    }

    @Test
    void createProductRejectsNegativeStock() {

        ProductRequest request = new ProductRequest(
                validTranslations(),
                validTranslations(),
                1L,
                BigDecimal.TEN,
                null,
                true,
                -1,
                false,
                PaymentCurrency.AFN);

        assertThrows(
                ApiException.class,
                () -> productService.createProduct(request));
    }

    @Test
    void createProductRejectsNullStock() {

        ProductRequest request = new ProductRequest(
                validTranslations(),
                validTranslations(),
                1L,
                BigDecimal.TEN,
                null,
                true,
                null,
                false,
                PaymentCurrency.AFN);

        assertThrows(
                ApiException.class,
                () -> productService.createProduct(request));
    }

    @Test
    void createProductRejectsMissingCategoryId() {

        ProductRequest request = new ProductRequest(
                validTranslations(),
                validTranslations(),
                null,
                BigDecimal.TEN,
                null,
                true,
                1,
                false,
                PaymentCurrency.AFN);

        assertThrows(
                ApiException.class,
                () -> productService.createProduct(request));
    }

    @Test
    void createProductRejectsNonexistentCategory() {

        when(categoryRepository.findById(99L))
                .thenReturn(Optional.empty());

        ProductRequest request = new ProductRequest(
                validTranslations(),
                validTranslations(),
                99L,
                BigDecimal.TEN,
                null,
                true,
                1,
                false,
                PaymentCurrency.AFN);

        assertThrows(
                ApiException.class,
                () -> productService.createProduct(request));

        verify(productRepository, never()).save(any());
    }

    // -------------------------------------------------
    // PRODUCT UPDATE TESTS
    // -------------------------------------------------

    @Test
    void updateProductUpdatesExistingProduct() {

        Product existing = createProduct(5L);

        ProductRequest request = validRequest();

        when(productRepository.findById(5L))
                .thenReturn(Optional.of(existing));

        when(categoryRepository.findById(1L))
                .thenReturn(Optional.of(category));

        when(productRepository.save(any(Product.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Product result = productService.updateProduct(5L, request);

        assertEquals(request.name(), result.getName());
        assertEquals(category, result.getCategory());
        assertEquals(new BigDecimal("25.00"), result.getPrice());
        assertEquals(PaymentCurrency.AFN, result.getCurrency());

        verify(productRepository).save(existing);
    }

    @Test
    void updateProductChangesCurrency() {

        Product existing = createProduct(5L);
        existing.setCurrency(PaymentCurrency.AFN);

        ProductRequest request = new ProductRequest(
                validTranslations(),
                validTranslations(),
                1L,
                new BigDecimal("25.00"),
                "image.png",
                true,
                10,
                true,
                PaymentCurrency.USD);

        when(productRepository.findById(5L))
                .thenReturn(Optional.of(existing));

        when(categoryRepository.findById(1L))
                .thenReturn(Optional.of(category));

        when(productRepository.save(any(Product.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Product result = productService.updateProduct(5L, request);

        assertEquals(PaymentCurrency.USD, result.getCurrency());
    }

    @Test
    void updateProductThrowsWhenProductDoesNotExist() {

        when(productRepository.findById(99L))
                .thenReturn(Optional.empty());

        assertThrows(
                ApiException.class,
                () -> productService.updateProduct(99L, validRequest()));

        verify(productRepository, never()).save(any());
    }

    @Test
    void updateProductRejectsInvalidRequest() {

        Product existing = createProduct(5L);

        when(productRepository.findById(5L))
                .thenReturn(Optional.of(existing));

        ProductRequest request = new ProductRequest(
                validTranslations(),
                validTranslations(),
                1L,
                new BigDecimal("-5.00"),
                null,
                true,
                1,
                false,
                PaymentCurrency.AFN);

        assertThrows(
                ApiException.class,
                () -> productService.updateProduct(5L, request));

        verify(productRepository, never()).save(any());
    }

    // -------------------------------------------------
    // PRODUCT DELETION TESTS
    // -------------------------------------------------

    @Test
    void deleteProductDeletesExistingProduct() {

        Product existing = createProduct(5L);

        when(productRepository.findById(5L))
                .thenReturn(Optional.of(existing));

        productService.deleteProduct(5L);

        verify(productRepository).delete(existing);
    }

    @Test
    void deleteProductThrowsWhenProductDoesNotExist() {

        when(productRepository.findById(99L))
                .thenReturn(Optional.empty());

        assertThrows(
                ApiException.class,
                () -> productService.deleteProduct(99L));

        verify(productRepository, never()).delete(any());
    }

    // -------------------------------------------------
    // HELPER METHODS
    // -------------------------------------------------

    private ProductRequest validRequest() {

        return new ProductRequest(
                validTranslations(),
                validTranslations(),
                1L,
                new BigDecimal("25.00"),
                "image.png",
                true,
                10,
                true,
                PaymentCurrency.AFN);
    }

    private Map<String, String> validTranslations() {

        return Map.of(
                "en", "Test Product",
                "fa", "محصول آزمایشی",
                "ps", "ازمایښتي محصول");
    }

    private Product createProduct(Long id) {

        Product product = new Product();

        product.setId(id);
        product.setName(validTranslations());
        product.setDescription(validTranslations());
        product.setCategory(category);
        product.setPrice(new BigDecimal("25.00"));
        product.setCurrency(PaymentCurrency.AFN);
        product.setAvailable(true);
        product.setStock(10);
        product.setFeatured(true);

        return product;
    }
}
