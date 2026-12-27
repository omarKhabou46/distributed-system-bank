package com.enset.chatbotservice.service;

public interface ServiceTokenProvider {

    /**
     * Returns a valid, non-expired OAuth2 access token for technical service-to-service MCP calls.
     */
    String getAccessToken();
}
