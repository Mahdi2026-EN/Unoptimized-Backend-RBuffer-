
package com.example.backend.service;

import com.example.backend.dto.CategoryRequest;
import com.example.backend.entity.Category;
import com.example.backend.repository.CategoryRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@Service
@Transactional
public class CategoryService {

    private final CategoryRepository categoryRepository;

    public CategoryService(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    // Get all active categories for customers.
    @Transactional(readOnly = true)
    public java.util.List<Category> getActiveCategories() {
        return categoryRepository.findByActiveTrueOrderByDisplayOrderAsc();
    }

    // Get all categories, including inactive ones, for admins.
    @Transactional(readOnly = true)
    public java.util.List<Category> getAllCategories() {
        return categoryRepository.findAllByOrderByDisplayOrderAsc();
    }

    // Get a category by ID.
    @Transactional(readOnly = true)
    public Category getCategoryById(Long id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Category not found."
                ));
    }

    // Get an active category by ID.
    @Transactional(readOnly = true)
    public Category getActiveCategoryById(Long id) {
        return categoryRepository.findByIdAndActiveTrue(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Category not found."
                ));
    }

    // Create a new category.
    public Category createCategory(CategoryRequest request) {

        validateCategory(request);

        Category category = new Category();

        category.setName(request.name());

        category.setDescription(
                hasAnyText(request.description())
                        ? request.description()
                        : null
        );

        category.setIcon(request.icon());
        category.setImage(request.image());

        category.setDisplayOrder(
                request.order() != null ? request.order() : 0
        );

        category.setActive(
                request.active() != null ? request.active() : true
        );

        return categoryRepository.save(category);
    }

    // Update an existing category.
    public Category updateCategory(Long id, CategoryRequest request) {

        validateCategory(request);

        Category existing = getCategoryById(id);

        existing.setName(request.name());

        existing.setDescription(
                hasAnyText(request.description())
                        ? request.description()
                        : null
        );

        // Preserve existing icon if no new icon is provided.
        if (request.icon() != null) {
            existing.setIcon(request.icon());
        }

        // Preserve existing image if no new image is provided.
        if (request.image() != null) {
            existing.setImage(request.image());
        }

        if (request.order() != null) {
            existing.setDisplayOrder(request.order());
        }

        if (request.active() != null) {
            existing.setActive(request.active());
        }

        return categoryRepository.save(existing);
    }

    // Soft-delete: deactivate instead of permanently deleting.
    public void deleteCategory(Long id) {

        Category category = getCategoryById(id);

        category.setActive(false);

        categoryRepository.save(category);
    }

    // Validate category information.
    private void validateCategory(CategoryRequest request) {

        if (request == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Category request cannot be empty."
            );
        }

        // All three language names are required.
        if (!hasAllLanguages(request.name())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Category name must be provided in English, Dari, and Pashto."
            );
        }

        // Description is optional, but if provided,
        // all three translations must be completed.
        if (hasAnyText(request.description())
                && !hasAllLanguages(request.description())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Description must be provided in English, Dari, and Pashto."
            );
        }

        // Display order cannot be negative.
        if (request.order() != null && request.order() < 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Display order cannot be negative."
            );
        }
    }

    // Check whether all required language translations exist.
    private boolean hasAllLanguages(Map<String, String> values) {

        if (values == null) {
            return false;
        }

        return isNotBlank(values.get("en"))
                && isNotBlank(values.get("fa"))
                && isNotBlank(values.get("ps"));
    }

    // Check whether at least one translation contains text.
    private boolean hasAnyText(Map<String, String> values) {

        return values != null
                && values.values().stream()
                .anyMatch(this::isNotBlank);
    }

    // Check whether a string is not null or blank.
    private boolean isNotBlank(String value) {
        return value != null && !value.isBlank();
    }
}
