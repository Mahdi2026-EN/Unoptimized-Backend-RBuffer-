
package com.example.backend.repository;

import com.example.backend.entity.WalletReservation;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface WalletReservationRepository
        extends JpaRepository<WalletReservation, Long> {

    Optional<WalletReservation> findByWalletIdAndReferenceTypeAndReferenceId(
            Long walletId,
            String referenceType,
            String referenceId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        select r from WalletReservation r
        where r.wallet.id = :walletId
        and r.referenceType = :referenceType
        and r.referenceId = :referenceId
        """)
    Optional<WalletReservation> findForUpdate(
            @Param("walletId") Long walletId,
            @Param("referenceType") String referenceType,
            @Param("referenceId") String referenceId
    );
}
