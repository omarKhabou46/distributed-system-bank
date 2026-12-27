package com.enset.chatbotservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Objects;

@Entity
@Table(
        name = "telegram_accounts",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_telegram_accounts_chat_id", columnNames = "telegram_chat_id"),
                @UniqueConstraint(name = "uk_telegram_accounts_customer_subject", columnNames = "customer_subject")
        }
)
@Getter
@NoArgsConstructor
public class TelegramAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "telegram_chat_id", nullable = false, unique = true)
    private Long telegramChatId;

    @Column(name = "customer_subject", nullable = false, unique = true, length = 255)
    private String customerSubject;

    @Column(name = "customer_email", length = 255)
    private String customerEmail;

    @Column(name = "linked_at", nullable = false)
    private Instant linkedAt;

    public TelegramAccount(Long telegramChatId, String customerSubject, String customerEmail, Instant linkedAt) {
        this.telegramChatId = Objects.requireNonNull(telegramChatId, "telegramChatId must not be null");
        this.customerSubject = Objects.requireNonNull(customerSubject, "customerSubject must not be null");
        this.customerEmail = customerEmail;
        this.linkedAt = Objects.requireNonNull(linkedAt, "linkedAt must not be null");
    }
}
