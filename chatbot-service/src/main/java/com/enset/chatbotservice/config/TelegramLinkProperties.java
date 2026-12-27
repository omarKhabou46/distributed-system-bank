package com.enset.chatbotservice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "telegram.link")
public record TelegramLinkProperties(
        long codeTtlSeconds,
        long cleanupIntervalMs,
        long expiredRetentionHours
) {
    public TelegramLinkProperties {
        if (codeTtlSeconds <= 0) {
            codeTtlSeconds = 300L;
        }
        if (cleanupIntervalMs <= 0) {
            cleanupIntervalMs = 300_000L;
        }
        if (expiredRetentionHours <= 0) {
            expiredRetentionHours = 24L;
        }
    }
}
