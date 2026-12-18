
package com.example.backend.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "wallet_reservations",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_wallet_reservation_reference",
                        columnNames = {
                                "wallet_id",
                                "reference_type",
                                "reference_id"
                        }
                )
        }
)
public class WalletReservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "wallet_id", nullable = false)
    private Wallet wallet;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private WalletReservationStatus status =
            WalletReservationStatus.ACTIVE;

    @Column(name = "reference_type", nullable = false, length = 50)
    private String referenceType;

    @Column(name = "reference_id", nullable = false, length = 100)
    private String referenceId;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    public WalletReservation() {
    }

    public WalletReservation(
            Wallet wallet,
            BigDecimal amount,
            String referenceType,
            String referenceId) {

        this.wallet = wallet;
        this.amount = amount;
        this.referenceType = referenceType;
        this.referenceId = referenceId;
        this.status = WalletReservationStatus.ACTIVE;
    }

    public Long getId() {
        return id;
    }

    public Wallet getWallet() {
        return wallet;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public WalletReservationStatus getStatus() {
        return status;
    }

    public void setStatus(WalletReservationStatus status) {
        this.status = status;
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

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
