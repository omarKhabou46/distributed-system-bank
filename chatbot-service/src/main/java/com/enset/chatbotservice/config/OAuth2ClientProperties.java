package com.enset.chatbotservice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "chatbot.oauth2.client")
public record OAuth2ClientProperties(
        String tokenUri,
        String clientId,
        String clientSecret,
        String scope,
        long refreshSkewSeconds
) {
    public OAuth2ClientProperties {
        if (refreshSkewSeconds < 0) {
            refreshSkewSeconds = 30L;
        }
    }
}
