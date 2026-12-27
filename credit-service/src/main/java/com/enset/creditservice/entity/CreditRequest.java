package com.enset.creditservice.entity;

import com.enset.creditservice.entity.enumiration.CreditRequestChannel;
import com.enset.creditservice.entity.enumiration.CreditRequestStatus;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "credit_requests")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreditRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, updatable = false)
    private String reference;

    @Column(nullable = false)
    private String customerEmail;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false)
    private Integer duration;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CreditRequestStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CreditRequestChannel channel;

    private String reasonOfCustomer;

    private String reasonOfBank;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    private LocalDateTime decidedAt;

    @PrePersist
    void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
        if (this.channel == null) {
            this.channel = CreditRequestChannel.ANGULAR;
        }
        if (this.status == null) {
            this.status = CreditRequestStatus.PENDING;
        }
    }
}
