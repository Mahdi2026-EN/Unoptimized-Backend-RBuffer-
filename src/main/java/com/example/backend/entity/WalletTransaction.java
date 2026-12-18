
package com.example.backend.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "wallet_transactions",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_wallet_transaction_reference",
                        columnNames = {
                                "wallet_id",
                                "type",
                                "reference_type",
                                "reference_id"
                        }
                )
        }
)
public class WalletTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "wallet_id", nullable = false)
    private Wallet wallet;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private WalletTransactionType type;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    // Signed changes: positive means increase, negative means decrease.
    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal balanceDelta;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal reservedDelta;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal balanceAfter;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal reservedBalanceAfter;

    @Column(nullable = false, length = 300)
    private String description;

    @Column(name = "reference_type", length = 50)
    private String referenceType;

    @Column(name = "reference_id", length = 100)
    private String referenceId;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public WalletTransaction() {
    }

    public WalletTransaction(
            Wallet wallet,
            WalletTransactionType type,
            BigDecimal amount,
            BigDecimal balanceDelta,
            BigDecimal reservedDelta,
            BigDecimal balanceAfter,
            BigDecimal reservedBalanceAfter,
            String description,
            String referenceType,
            String referenceId) {

        this.wallet = wallet;
        this.type = type;
        this.amount = amount;
        this.balanceDelta = balanceDelta;
        this.reservedDelta = reservedDelta;
        this.balanceAfter = balanceAfter;
        this.reservedBalanceAfter = reservedBalanceAfter;
        this.description = description;
        this.referenceType = referenceType;
        this.referenceId = referenceId;
    }

    public Long getId() {
        return id;
    }

    public Wallet getWallet() {
        return wallet;
    }

    public WalletTransactionType getType() {
        return type;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public BigDecimal getBalanceDelta() {
        return balanceDelta;
    }

    public BigDecimal getReservedDelta() {
        return reservedDelta;
    }

    public BigDecimal getBalanceAfter() {
        return balanceAfter;
    }

    public BigDecimal getReservedBalanceAfter() {
        return reservedBalanceAfter;
    }

    public String getDescription() {
        return description;
    }

    public String getReferenceType() {
        return referenceType;
    }

    public String getReferenceId() {
        return referenceId;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }
}
