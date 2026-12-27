package com.enset.chatbotservice.dto;

import java.time.Instant;

public record TelegramLinkStatusResponse(
        boolean linked,
        String customerEmail,
        Instant linkedAt
) {
    public static TelegramLinkStatusResponse unlinked() {
        return new TelegramLinkStatusResponse(false, null, null);
    }
}
