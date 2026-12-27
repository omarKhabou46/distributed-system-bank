package com.enset.chatbotservice.service;

import com.enset.chatbotservice.config.OAuth2ClientProperties;
import com.enset.chatbotservice.exception.ServiceTokenException;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Acquires and caches in-memory OAuth2 client_credentials tokens from Keycloak.
 * Tokens are never persisted to the database and are refreshed before expiration.
 */
@Service
@Slf4j
public class KeycloakServiceTokenProvider implements ServiceTokenProvider {

    private final RestClient restClient;
    private final OAuth2ClientProperties properties;
    private final Clock clock;
    private final ReentrantLock refreshLock = new ReentrantLock();

    private volatile CachedToken cachedToken;

    @Autowired
    public KeycloakServiceTokenProvider(
            RestClient.Builder restClientBuilder,
            OAuth2ClientProperties properties,
            Clock clock
    ) {
        this(restClientBuilder.build(), properties, clock);
    }

    KeycloakServiceTokenProvider(
            RestClient restClient,
            OAuth2ClientProperties properties,
            Clock clock
    ) {
        this.restClient = restClient;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public String getAccessToken() {
        Instant now = Instant.now(clock);
        CachedToken current = this.cachedToken;
        if (current != null && current.isUsable(now, properties.refreshSkewSeconds())) {
            return current.accessToken();
        }

        refreshLock.lock();
//        try {
//            now = Instant.now(clock);
//            current = this.cachedToken;
//            if (current != null && current.isUsable(now, properties.refreshSkewSeconds())) {
//                return current.accessToken();
//            }
//
//            CachedToken refreshed = fetchNewToken();
//            this.cachedToken = refreshed;
//            return refreshed.accessToken();
//        } finally {
//            refreshLock.unlock();
//        }
    }

    public void invalidateCachedToken() {
        this.cachedToken = null;
    }

    private CachedToken fetchNewToken() {
        validateConfiguration();

        MultiValueMap<String, String> formData = new LinkedMultiValueMap<>();
        formData.add("grant_type", "client_credentials");
        formData.add("client_id", properties.clientId());
        formData.add("client_secret", properties.clientSecret());
        if (StringUtils.hasText(properties.scope())) {
            formData.add("scope", properties.scope().trim());
        }

        Instant requestStart = Instant.now(clock);
        TokenResponse response;
        try {
            response = restClient.post()
                    .uri(properties.tokenUri())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(formData)
                    .retrieve()
                    .body(TokenResponse.class);
        } catch (RestClientException ex) {
            throw new ServiceTokenException(
                    "Unable to acquire Keycloak client_credentials token from " + properties.tokenUri(),
                    ex
            );
        }

        if (response == null || !StringUtils.hasText(response.accessToken())) {
            throw new ServiceTokenException("Keycloak token response did not contain an access_token");
        }
        if (response.expiresIn() == null || response.expiresIn() <= 0) {
            throw new ServiceTokenException("Keycloak token response returned an invalid expires_in value");
        }

        Instant expiresAt = requestStart.plusSeconds(response.expiresIn());
        log.debug("Acquired fresh Keycloak service access token (expiresAt={})", expiresAt);
        return new CachedToken(response.accessToken(), expiresAt);
    }

    private void validateConfiguration() {
        if (!StringUtils.hasText(properties.tokenUri())
                || !StringUtils.hasText(properties.clientId())
                || !StringUtils.hasText(properties.clientSecret())) {
            throw new ServiceTokenException(
                    "OAuth2 client_credentials is not fully configured " +
                            "(check chatbot.oauth2.client.token-uri, client-id, and client-secret)"
            );
        }
    }

    private record CachedToken(String accessToken, Instant expiresAt) {
        boolean isUsable(Instant now, long refreshSkewSeconds) {
            if (!StringUtils.hasText(accessToken) || expiresAt == null) {
                return false;
            }
            if (!now.isBefore(expiresAt)) {
                return false;
            }
            return now.plusSeconds(refreshSkewSeconds).isBefore(expiresAt);
        }
    }

    record TokenResponse(
            @JsonProperty("access_token") String accessToken,
            @JsonProperty("expires_in") Long expiresIn,
            @JsonProperty("token_type") String tokenType
    ) {
    }
}
