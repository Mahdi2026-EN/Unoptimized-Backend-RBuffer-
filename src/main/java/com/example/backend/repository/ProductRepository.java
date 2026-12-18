
package com.example.backend.repository;

import com.example.backend.entity.Product;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ProductRepository extends JpaRepository<Product, Long> {

    // Get all available products.
    List<Product> findByAvailableTrue();

    // Get available products ordered by newest first.
    List<Product> findByAvailableTrueOrderByCreatedAtDesc();

    // Get available featured products.
    List<Product> findByAvailableTrueAndFeaturedTrue();

    // Get one public preview product by ID.
    Optional<Product> findByIdAndAvailableTrueAndFeaturedTrue(Long id);

    // Get products belonging to a specific category.
    List<Product> findByCategoryId(Long categoryId);

    // Get available products belonging to a specific category.
    List<Product> findByCategoryIdAndAvailableTrue(Long categoryId);

    // Get all products ordered by newest first.
    List<Product> findAllByOrderByCreatedAtDesc();

    // Get featured products.
    List<Product> findByFeaturedTrue();

    // Check whether a category has any products.
    boolean existsByCategoryId(Long categoryId);

    // Lock product stock during order placement and restoration.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p WHERE p.id = :id")
    Optional<Product> findByIdForUpdate(@Param("id") Long id);
}
