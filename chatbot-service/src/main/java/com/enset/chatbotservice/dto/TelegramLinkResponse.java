package com.enset.chatbotservice.dto;

import java.time.Instant;

public record TelegramLinkResponse(
        String telegramLink,
        Instant expiresAt,
        long expiresInSeconds
) {
}
