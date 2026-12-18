
package com.example.backend.repository;

import com.example.backend.entity.IdentityDocument;
import com.example.backend.entity.IdentityVerificationStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;

public interface IdentityDocumentRepository
        extends JpaRepository<IdentityDocument, Long> {

    List<IdentityDocument> findByUser_IdOrderByUploadedAtDesc(Long userId);

    Optional<IdentityDocument> findByIdAndUser_Id(
            Long documentId,
            Long userId
    );

    List<IdentityDocument> findByStatusOrderByUploadedAtAsc(
            IdentityVerificationStatus status
    );

    boolean existsByUser_IdAndStatus(
            Long userId,
            IdentityVerificationStatus status
    );

    Optional<IdentityDocument>
    findFirstByFileHashAndFileHashAlgorithmOrderByUploadedAtAsc(
            String fileHash,
            String fileHashAlgorithm
    );

    Optional<IdentityDocument>
    findFirstByFileHashAndFileHashAlgorithmIsNullOrderByUploadedAtAsc(
            String fileHash
    );

    List<IdentityDocument> findAllByOrderByUploadedAtAsc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM IdentityDocument d WHERE d.id = :id")
    Optional<IdentityDocument> findByIdForUpdate(@Param("id") Long id);
}
