
package com.example.backend.repository;

import com.example.backend.entity.PaymentCurrency;
import com.example.backend.entity.Wallet;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface WalletRepository extends JpaRepository<Wallet, Long> {

    List<Wallet> findByUserIdOrderByCurrencyAsc(Long userId);

    Optional<Wallet> findByUserIdAndCurrency(
            Long userId,
            PaymentCurrency currency
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        select w from Wallet w
        where w.user.id = :userId
        and w.currency = :currency
        """)
    Optional<Wallet> findByUserIdAndCurrencyForUpdate(
            @Param("userId") Long userId,
            @Param("currency") PaymentCurrency currency
    );
}
