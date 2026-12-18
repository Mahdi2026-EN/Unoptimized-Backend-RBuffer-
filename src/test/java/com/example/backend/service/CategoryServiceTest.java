
package com.example.backend.service;

import com.example.backend.dto.CategoryRequest;
import com.example.backend.entity.Category;
import com.example.backend.repository.CategoryRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CategoryServiceTest {

    @Mock
    private CategoryRepository categoryRepository;

    @InjectMocks
    private CategoryService categoryService;

    private Map<String, String> validName;
    private Map<String, String> validDescription;

    @BeforeEach
    void setUp() {
        validName = Map.of(
                "en", "Electronics",
                "fa", "الکترونیک",
                "ps", "برېښنايي توکي"
        );

        validDescription = Map.of(
                "en", "Electronic products",
                "fa", "محصولات الکترونیکی",
                "ps", "برېښنايي محصولات"
        );
    }

    private CategoryRequest validRequest() {
        return new CategoryRequest(
                validName,
                validDescription,
                "laptop",
                "electronics.jpg",
                2,
                true
        );
    }

    private Category existingCategory(Long id) {
        Category category = new Category();
        category.setId(id);
        category.setName(validName);
        category.setDescription(validDescription);
        category.setIcon("old-icon");
        category.setImage("old-image.jpg");
        category.setDisplayOrder(5);
        category.setActive(true);
        return category;
    }

    // --------------------------------------------------
    // RETRIEVAL TESTS
    // --------------------------------------------------

    @Test
    void getActiveCategoriesReturnsActiveCategories() {
        List<Category> categories = List.of(existingCategory(1L));

        when(categoryRepository.findByActiveTrueOrderByDisplayOrderAsc())
                .thenReturn(categories);

        assertEquals(categories, categoryService.getActiveCategories());

        verify(categoryRepository)
                .findByActiveTrueOrderByDisplayOrderAsc();
    }

    @Test
    void getAllCategoriesReturnsAllCategories() {
        List<Category> categories = List.of(
                existingCategory(1L),
                existingCategory(2L)
        );

        when(categoryRepository.findAllByOrderByDisplayOrderAsc())
                .thenReturn(categories);

        assertEquals(categories, categoryService.getAllCategories());

        verify(categoryRepository).findAllByOrderByDisplayOrderAsc();
    }

    @Test
    void getCategoryByIdReturnsCategory() {
        Category category = existingCategory(1L);

        when(categoryRepository.findById(1L))
                .thenReturn(Optional.of(category));

        assertEquals(category, categoryService.getCategoryById(1L));
    }

    @Test
    void getCategoryByIdThrowsWhenCategoryDoesNotExist() {
        when(categoryRepository.findById(99L))
                .thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> categoryService.getCategoryById(99L)
        );

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
    }

    @Test
    void getActiveCategoryByIdReturnsActiveCategory() {
        Category category = existingCategory(1L);

        when(categoryRepository.findByIdAndActiveTrue(1L))
                .thenReturn(Optional.of(category));

        assertEquals(category, categoryService.getActiveCategoryById(1L));
    }

    @Test
    void getActiveCategoryByIdThrowsWhenCategoryIsNotActiveOrMissing() {
        when(categoryRepository.findByIdAndActiveTrue(99L))
                .thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> categoryService.getActiveCategoryById(99L)
        );

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
    }

    // --------------------------------------------------
    // CREATE TESTS
    // --------------------------------------------------

    @Test
    void createCategorySavesAllProvidedFields() {
        when(categoryRepository.save(any(Category.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Category result = categoryService.createCategory(validRequest());

        assertEquals(validName, result.getName());
        assertEquals(validDescription, result.getDescription());
        assertEquals("laptop", result.getIcon());
        assertEquals("electronics.jpg", result.getImage());
        assertEquals(2, result.getDisplayOrder());
        assertTrue(result.getActive());

        verify(categoryRepository).save(any(Category.class));
    }

    @Test
    void createCategoryUsesDefaultOrderAndActiveStatus() {
        when(categoryRepository.save(any(Category.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CategoryRequest request = new CategoryRequest(
                validName,
                null,
                null,
                null,
                null,
                null
        );

        Category result = categoryService.createCategory(request);

        assertEquals(0, result.getDisplayOrder());
        assertTrue(result.getActive());
        assertNull(result.getDescription());
    }

    @Test
    void createCategoryStoresDescriptionAsNullWhenAllTranslationsAreBlank() {
        when(categoryRepository.save(any(Category.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CategoryRequest request = new CategoryRequest(
                validName,
                Map.of("en", " ", "fa", "", "ps", " "),
                null,
                null,
                0,
                true
        );

        Category result = categoryService.createCategory(request);

        assertNull(result.getDescription());
    }

    @Test
    void createCategoryAcceptsExplicitInactiveStatus() {
        when(categoryRepository.save(any(Category.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CategoryRequest request = new CategoryRequest(
                validName,
                null,
                null,
                null,
                0,
                false
        );

        Category result = categoryService.createCategory(request);

        assertFalse(result.getActive());
    }

    @Test
    void createCategoryRejectsNullRequest() {
        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> categoryService.createCategory(null)
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verify(categoryRepository, never()).save(any(Category.class));
    }

    @Test
    void createCategoryRejectsMissingName() {
        CategoryRequest request = new CategoryRequest(
                null, null, null, null, null, null
        );

        assertThrows(
                ResponseStatusException.class,
                () -> categoryService.createCategory(request)
        );

        verify(categoryRepository, never()).save(any(Category.class));
    }

    @Test
    void createCategoryRejectsMissingLanguageTranslation() {
        Map<String, String> incompleteName = Map.of(
                "en", "Electronics",
                "fa", "الکترونیک"
        );

        CategoryRequest request = new CategoryRequest(
                incompleteName, null, null, null, null, null
        );

        assertThrows(
                ResponseStatusException.class,
                () -> categoryService.createCategory(request)
        );
    }

    @Test
    void createCategoryRejectsBlankLanguageTranslation() {
        Map<String, String> incompleteName = Map.of(
                "en", "Electronics",
                "fa", " ",
                "ps", "برېښنايي توکي"
        );

        CategoryRequest request = new CategoryRequest(
                incompleteName, null, null, null, null, null
        );

        assertThrows(
                ResponseStatusException.class,
                () -> categoryService.createCategory(request)
        );
    }

    @Test
    void createCategoryRejectsIncompleteDescriptionTranslations() {
        Map<String, String> incompleteDescription = Map.of(
                "en", "Electronic products",
                "fa", "محصولات الکترونیکی"
        );

        CategoryRequest request = new CategoryRequest(
                validName,
                incompleteDescription,
                null,
                null,
                null,
                null
        );

        assertThrows(
                ResponseStatusException.class,
                () -> categoryService.createCategory(request)
        );
    }

    @Test
    void createCategoryRejectsNegativeDisplayOrder() {
        CategoryRequest request = new CategoryRequest(
                validName,
                null,
                null,
                null,
                -1,
                null
        );

        assertThrows(
                ResponseStatusException.class,
                () -> categoryService.createCategory(request)
        );

        verify(categoryRepository, never()).save(any(Category.class));
    }

    // --------------------------------------------------
    // UPDATE TESTS
    // --------------------------------------------------

    @Test
    void updateCategoryChangesProvidedFields() {
        when(categoryRepository.save(any(Category.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Category existing = existingCategory(1L);

        when(categoryRepository.findById(1L))
                .thenReturn(Optional.of(existing));

        Map<String, String> updatedName = Map.of(
                "en", "Computers",
                "fa", "کمپیوترها",
                "ps", "کمپیوټرونه"
        );

        CategoryRequest request = new CategoryRequest(
                updatedName,
                validDescription,
                "computer",
                "computers.jpg",
                3,
                false
        );

        Category result = categoryService.updateCategory(1L, request);

        assertEquals(updatedName, result.getName());
        assertEquals("computer", result.getIcon());
        assertEquals("computers.jpg", result.getImage());
        assertEquals(3, result.getDisplayOrder());
        assertFalse(result.getActive());

        verify(categoryRepository).save(existing);
    }

    @Test
    void updateCategoryPreservesIconWhenNotProvided() {
        when(categoryRepository.save(any(Category.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Category existing = existingCategory(1L);

        when(categoryRepository.findById(1L))
                .thenReturn(Optional.of(existing));

        CategoryRequest request = new CategoryRequest(
                validName, null, null, null, null, null
        );

        Category result = categoryService.updateCategory(1L, request);

        assertEquals("old-icon", result.getIcon());
    }

    @Test
    void updateCategoryPreservesImageWhenNotProvided() {
        when(categoryRepository.save(any(Category.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Category existing = existingCategory(1L);

        when(categoryRepository.findById(1L))
                .thenReturn(Optional.of(existing));

        CategoryRequest request = new CategoryRequest(
                validName, null, null, null, null, null
        );

        Category result = categoryService.updateCategory(1L, request);

        assertEquals("old-image.jpg", result.getImage());
    }

    @Test
    void updateCategoryPreservesOrderAndActiveStatusWhenNotProvided() {
        when(categoryRepository.save(any(Category.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Category existing = existingCategory(1L);

        when(categoryRepository.findById(1L))
                .thenReturn(Optional.of(existing));

        CategoryRequest request = new CategoryRequest(
                validName, null, null, null, null, null
        );

        Category result = categoryService.updateCategory(1L, request);

        assertEquals(5, result.getDisplayOrder());
        assertTrue(result.getActive());
    }

    @Test
    void updateCategorySetsDescriptionToNullWhenNotProvided() {
        when(categoryRepository.save(any(Category.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Category existing = existingCategory(1L);

        when(categoryRepository.findById(1L))
                .thenReturn(Optional.of(existing));

        CategoryRequest request = new CategoryRequest(
                validName, null, null, null, null, null
        );

        Category result = categoryService.updateCategory(1L, request);

        assertNull(result.getDescription());
    }

    @Test
    void updateCategoryThrowsWhenCategoryDoesNotExist() {
        when(categoryRepository.findById(99L))
                .thenReturn(Optional.empty());

        assertThrows(
                ResponseStatusException.class,
                () -> categoryService.updateCategory(99L, validRequest())
        );

        verify(categoryRepository, never()).save(any(Category.class));
    }

    @Test
    void updateCategoryRejectsInvalidRequest() {
        CategoryRequest request = new CategoryRequest(
                null, null, null, null, null, null
        );

        assertThrows(
                ResponseStatusException.class,
                () -> categoryService.updateCategory(1L, request)
        );

        verify(categoryRepository, never()).findById(any());
        verify(categoryRepository, never()).save(any(Category.class));
    }

    // --------------------------------------------------
    // DELETE TESTS
    // --------------------------------------------------

    @Test
    void deleteCategoryDeactivatesCategoryInsteadOfDeletingIt() {
        when(categoryRepository.save(any(Category.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Category existing = existingCategory(1L);

        when(categoryRepository.findById(1L))
                .thenReturn(Optional.of(existing));

        categoryService.deleteCategory(1L);

        assertFalse(existing.getActive());

        verify(categoryRepository).save(existing);
        verify(categoryRepository, never()).delete(any(Category.class));
        verify(categoryRepository, never()).deleteById(any());
    }

    @Test
    void deleteCategoryThrowsWhenCategoryDoesNotExist() {
        when(categoryRepository.findById(99L))
                .thenReturn(Optional.empty());

        assertThrows(
                ResponseStatusException.class,
                () -> categoryService.deleteCategory(99L)
        );

        verify(categoryRepository, never()).save(any(Category.class));
    }
}
