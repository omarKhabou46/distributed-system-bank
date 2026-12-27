package com.enset.chatbotservice.service;

import com.enset.chatbotservice.config.OAuth2ClientProperties;
import com.enset.chatbotservice.exception.ServiceTokenException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class KeycloakServiceTokenProviderTest {

    private static final String TOKEN_URI = "http://localhost:8080/realms/bank-realm/protocol/openid-connect/token";

    @Test
    void getAccessToken_fetchesCachesAndRefreshesBeforeExpiration() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        server.expect(requestTo(TOKEN_URI))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
                .andRespond(withSuccess(
                        "{\"access_token\":\"token-1\",\"expires_in\":300,\"token_type\":\"Bearer\"}",
                        MediaType.APPLICATION_JSON
                ));

        server.expect(requestTo(TOKEN_URI))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"access_token\":\"token-2\",\"expires_in\":300,\"token_type\":\"Bearer\"}",
                        MediaType.APPLICATION_JSON
                ));

        MutableClock clock = new MutableClock(Instant.parse("2026-12-27T15:00:00Z"));
        OAuth2ClientProperties props = new OAuth2ClientProperties(
                TOKEN_URI,
                "chatbot-service",
                "super-secret",
                "",
                30L
        );

        KeycloakServiceTokenProvider provider = new KeycloakServiceTokenProvider(builder.build(), props, clock);

        assertThat(provider.getAccessToken()).isEqualTo("token-1");

        // Still well within validity window -> served from in-memory cache without calling Keycloak again.
        clock.advance(Duration.ofSeconds(120));
        assertThat(provider.getAccessToken()).isEqualTo("token-1");

        // Entering the 30-second refresh skew window -> automatically fetches a fresh token before expiry.
        clock.advance(Duration.ofSeconds(151));
        assertThat(provider.getAccessToken()).isEqualTo("token-2");

        server.verify();
    }

    @Test
    void getAccessToken_throwsWhenCredentialsAreNotConfigured() {
        OAuth2ClientProperties props = new OAuth2ClientProperties(
                TOKEN_URI,
                "chatbot-service",
                "",
                "",
                30L
        );
        KeycloakServiceTokenProvider provider = new KeycloakServiceTokenProvider(
                RestClient.builder().build(),
                props,
                Clock.fixed(Instant.parse("2026-12-27T15:00:00Z"), ZoneOffset.UTC)
        );

        assertThatThrownBy(provider::getAccessToken)
                .isInstanceOf(ServiceTokenException.class)
                .hasMessageContaining("not fully configured");
    }

    @Test
    void getAccessToken_throwsWhenKeycloakRejectsCredentials() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        server.expect(requestTo(TOKEN_URI))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        OAuth2ClientProperties props = new OAuth2ClientProperties(
                TOKEN_URI,
                "chatbot-service",
                "wrong-secret",
                "",
                30L
        );
        KeycloakServiceTokenProvider provider = new KeycloakServiceTokenProvider(
                builder.build(),
                props,
                Clock.fixed(Instant.parse("2026-12-27T15:00:00Z"), ZoneOffset.UTC)
        );

        assertThatThrownBy(provider::getAccessToken)
                .isInstanceOf(ServiceTokenException.class)
                .hasMessageContaining("Unable to acquire");

        server.verify();
    }

    private static final class MutableClock extends Clock {
        private Instant current;

        private MutableClock(Instant initial) {
            this.current = initial;
        }

        void advance(Duration duration) {
            this.current = this.current.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }
}
