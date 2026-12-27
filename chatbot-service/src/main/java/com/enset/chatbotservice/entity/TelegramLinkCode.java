package com.enset.chatbotservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Objects;

@Entity
@Table(
        name = "telegram_link_codes",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_telegram_link_codes_hash", columnNames = "code_hash")
        },
        indexes = {
                @Index(name = "idx_telegram_link_codes_subject_used", columnList = "customer_subject, used"),
                @Index(name = "idx_telegram_link_codes_expires_at", columnList = "expires_at")
        }
)
@Getter
@NoArgsConstructor
public class TelegramLinkCode {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "code_hash", nullable = false, unique = true, length = 64)
    private String codeHash;

    @Column(name = "customer_subject", nullable = false, length = 255)
    private String customerSubject;

    @Column(name = "customer_email", length = 255)
    private String customerEmail;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used", nullable = false)
    private boolean used;

    @Column(name = "used_at")
    private Instant usedAt;

    @Version
    @Column(name = "version")
    private Long version;

    public TelegramLinkCode(
            String codeHash,
            String customerSubject,
            String customerEmail,
            Instant createdAt,
            Instant expiresAt
    ) {
        this.codeHash = Objects.requireNonNull(codeHash, "codeHash must not be null");
        this.customerSubject = Objects.requireNonNull(customerSubject, "customerSubject must not be null");
        this.customerEmail = customerEmail;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt must not be null");
        this.used = false;
    }

    public boolean isExpired(Instant now) {
        return !now.isBefore(this.expiresAt);
    }

    public void markUsed(Instant now) {
        this.used = true;
        this.usedAt = Objects.requireNonNull(now, "now must not be null");
    }
}
