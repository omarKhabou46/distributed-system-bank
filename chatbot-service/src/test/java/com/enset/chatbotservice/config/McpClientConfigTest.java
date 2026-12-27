package com.enset.chatbotservice.config;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.client.transport.customizer.McpSyncHttpClientRequestCustomizer;
import io.modelcontextprotocol.common.McpTransportContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.mcp.customizer.McpClientCustomizer;
import org.springframework.ai.model.tool.internal.ToolCallReactiveContextHolder;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import reactor.util.context.Context;

import java.net.URI;
import java.net.http.HttpRequest;
import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class McpClientConfigTest {

    private final McpClientConfig config = new McpClientConfig();

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        ToolCallReactiveContextHolder.clearContext();
    }

    @Test
    void resolveTransportContext_returnsEmptyWhenUnauthenticated() {
        McpTransportContext context = config.resolveTransportContext();

        assertThat(context).isEqualTo(McpTransportContext.EMPTY);
        assertThat(context.get(McpClientConfig.ACCESS_TOKEN_KEY)).isNull();
    }

    @Test
    void resolveTransportContext_extractsJwtFromSecurityContextForSyncRequests() {
        Jwt jwt = new Jwt(
                "sync-jwt-token-value",
                Instant.now(),
                Instant.now().plusSeconds(300),
                Map.of("alg", "RS256"),
                Map.of("sub", "user-1")
        );
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));

        McpTransportContext context = config.resolveTransportContext();

        assertThat(context.get(McpClientConfig.ACCESS_TOKEN_KEY)).isEqualTo("sync-jwt-token-value");
    }

    @Test
    void resolveTransportContext_extractsJwtFromReactiveContextOnBoundedElasticThread() {
        McpTransportContext expected = McpClientConfig.createTransportContext("stream-jwt-token-value");

        // Simulates ToolCallingAdvisor.handleToolCallRecursion running on Schedulers.boundedElastic()
        // where SecurityContextHolder is empty and Reactor Context is bridged via ToolCallReactiveContextHolder.
        McpTransportContext resolved = Mono.deferContextual(ctx -> {
                    try {
                        ToolCallReactiveContextHolder.setContext(ctx);
                        return Mono.just(config.resolveTransportContext());
                    } finally {
                        ToolCallReactiveContextHolder.clearContext();
                    }
                })
                .subscribeOn(Schedulers.boundedElastic())
                .contextWrite(Context.of(McpTransportContext.KEY, expected))
                .block();

        assertThat(resolved).isNotNull();
        assertThat(resolved.get(McpClientConfig.ACCESS_TOKEN_KEY)).isEqualTo("stream-jwt-token-value");
    }

    @Test
    void requestCustomizer_addsBearerAuthorizationHeaderFromTransportContext() {
        McpSyncHttpClientRequestCustomizer customizer = config.mcpSyncHttpClientRequestCustomizer();
        HttpRequest.Builder requestBuilder = HttpRequest.newBuilder();
        URI endpoint = URI.create("http://localhost:8056/mcp");
        McpTransportContext context = McpClientConfig.createTransportContext("my-keycloak-jwt");

        customizer.customize(requestBuilder, "POST", endpoint, "{}", context);

        HttpRequest request = requestBuilder.uri(endpoint).POST(HttpRequest.BodyPublishers.ofString("{}")).build();
        assertThat(request.headers().firstValue(HttpHeaders.AUTHORIZATION))
                .contains("Bearer my-keycloak-jwt");
    }

    @Test
    void requestCustomizer_handlesEmptyContextWithoutThrowing() {
        McpSyncHttpClientRequestCustomizer customizer = config.mcpSyncHttpClientRequestCustomizer();
        HttpRequest.Builder requestBuilder = HttpRequest.newBuilder();
        URI endpoint = URI.create("http://localhost:8057/mcp");

        customizer.customize(requestBuilder, "DELETE", endpoint, null, McpTransportContext.EMPTY);

        HttpRequest request = requestBuilder.uri(endpoint).DELETE().build();
        assertThat(request.headers().firstValue(HttpHeaders.AUTHORIZATION)).isEmpty();
    }

    @Test
    void mcpSyncClientCustomizer_configuresSyncClientWithoutInitializingOnBuild() {
        HttpClientStreamableHttpTransport transport = HttpClientStreamableHttpTransport
                .builder("http://localhost:8056")
                .endpoint("/mcp")
                .httpRequestCustomizer(config.mcpSyncHttpClientRequestCustomizer())
                .build();

        McpClient.SyncSpec spec = McpClient.sync(transport);
        McpClientCustomizer<McpClient.SyncSpec> customizer = config.mcpSyncClientCustomizer();
        customizer.customize("customers", spec);

        try (McpSyncClient client = spec.build()) {
            assertThat(client.isInitialized()).isFalse();
        }
    }

    @Test
    void resolveTransportContext_isolatesConcurrentStreamingUsersOnBoundedElastic() {
        Mono<String> userA = Mono.deferContextual(ctx -> {
                    try {
                        ToolCallReactiveContextHolder.setContext(ctx);
                        return Mono.just((String) config.resolveTransportContext().get(McpClientConfig.ACCESS_TOKEN_KEY));
                    } finally {
                        ToolCallReactiveContextHolder.clearContext();
                    }
                })
                .subscribeOn(Schedulers.boundedElastic())
                .contextWrite(Context.of(McpTransportContext.KEY, McpClientConfig.createTransportContext("jwt-user-A")));

        Mono<String> userB = Mono.deferContextual(ctx -> {
                    try {
                        ToolCallReactiveContextHolder.setContext(ctx);
                        return Mono.just((String) config.resolveTransportContext().get(McpClientConfig.ACCESS_TOKEN_KEY));
                    } finally {
                        ToolCallReactiveContextHolder.clearContext();
                    }
                })
                .subscribeOn(Schedulers.boundedElastic())
                .contextWrite(Context.of(McpTransportContext.KEY, McpClientConfig.createTransportContext("jwt-user-B")));

        var results = Mono.zip(userA, userB).block();
        assertThat(results).isNotNull();
        assertThat(results.getT1()).isEqualTo("jwt-user-A");
        assertThat(results.getT2()).isEqualTo("jwt-user-B");
    }

    @Test
    void requestCustomizer_addsDelegatedIdentityHeadersForTelegramContext() {
        McpSyncHttpClientRequestCustomizer customizer = config.mcpSyncHttpClientRequestCustomizer();
        HttpRequest.Builder requestBuilder = HttpRequest.newBuilder();
        URI endpoint = URI.create("http://localhost:8058/mcp");
        McpTransportContext context = McpClientConfig.createDelegatedTransportContext(
                "service-account-jwt",
                "keycloak-sub-123",
                "alice@ebank.ma",
                "TELEGRAM"
        );

        customizer.customize(requestBuilder, "POST", endpoint, "{}", context);

        HttpRequest request = requestBuilder.uri(endpoint).POST(HttpRequest.BodyPublishers.ofString("{}")).build();
        assertThat(request.headers().firstValue(HttpHeaders.AUTHORIZATION))
                .contains("Bearer service-account-jwt");
        assertThat(request.headers().firstValue(McpClientConfig.DELEGATED_USER_SUB_HEADER))
                .contains("keycloak-sub-123");
        assertThat(request.headers().firstValue(McpClientConfig.DELEGATED_USER_EMAIL_HEADER))
                .contains("alice@ebank.ma");
        assertThat(request.headers().firstValue(McpClientConfig.AUTH_CHANNEL_HEADER))
                .contains("TELEGRAM");
    }

    @Test
    void requestCustomizer_omitsOptionalDelegatedEmailHeaderWhenBlank() {
        McpSyncHttpClientRequestCustomizer customizer = config.mcpSyncHttpClientRequestCustomizer();
        HttpRequest.Builder requestBuilder = HttpRequest.newBuilder();
        URI endpoint = URI.create("http://localhost:8058/mcp");
        McpTransportContext context = McpClientConfig.createDelegatedTransportContext(
                "service-account-jwt",
                "keycloak-sub-456",
                null,
                "TELEGRAM"
        );

        customizer.customize(requestBuilder, "POST", endpoint, "{}", context);

        HttpRequest request = requestBuilder.uri(endpoint).POST(HttpRequest.BodyPublishers.ofString("{}")).build();
        assertThat(request.headers().firstValue(HttpHeaders.AUTHORIZATION))
                .contains("Bearer service-account-jwt");
        assertThat(request.headers().firstValue(McpClientConfig.DELEGATED_USER_SUB_HEADER))
                .contains("keycloak-sub-456");
        assertThat(request.headers().firstValue(McpClientConfig.DELEGATED_USER_EMAIL_HEADER)).isEmpty();
        assertThat(request.headers().firstValue(McpClientConfig.AUTH_CHANNEL_HEADER))
                .contains("TELEGRAM");
    }
}
