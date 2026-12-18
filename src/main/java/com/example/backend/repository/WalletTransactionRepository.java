
package com.example.backend.repository;

import com.example.backend.entity.WalletTransaction;
import com.example.backend.entity.WalletTransactionType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WalletTransactionRepository
        extends JpaRepository<WalletTransaction, Long> {

    // Get wallet transaction history.
    List<WalletTransaction> findByWalletIdOrderByCreatedAtDesc(
            Long walletId
    );

    // Check whether a transaction with this reference already exists.
    boolean existsByWalletIdAndTypeAndReferenceTypeAndReferenceId(
            Long walletId,
            WalletTransactionType type,
            String referenceType,
            String referenceId
    );

    // Find a specific transaction, such as the original purchase for a refund.
    Optional<WalletTransaction> findByWalletIdAndTypeAndReferenceTypeAndReferenceId(
            Long walletId,
            WalletTransactionType type,
            String referenceType,
            String referenceId
    );
}
