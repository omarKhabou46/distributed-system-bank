package com.enset.chatbotservice.config;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.transport.customizer.McpSyncHttpClientRequestCustomizer;
import io.modelcontextprotocol.common.McpTransportContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.mcp.customizer.McpClientCustomizer;
import org.springframework.ai.model.tool.internal.ToolCallReactiveContextHolder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;
import reactor.util.context.ContextView;

import java.util.LinkedHashMap;
import java.util.Map;

@Configuration
public class McpClientConfig {

    private static final Logger log = LoggerFactory.getLogger(McpClientConfig.class);

    public static final String ACCESS_TOKEN_KEY = "accessToken";
    public static final String CUSTOMER_SUBJECT_KEY = "customerSubject";
    public static final String CUSTOMER_EMAIL_KEY = "customerEmail";
    public static final String AUTH_CHANNEL_KEY = "authChannel";

    public static final String DELEGATED_USER_SUB_HEADER = "X-Delegated-User-Sub";
    public static final String DELEGATED_USER_EMAIL_HEADER = "X-Delegated-User-Email";
    public static final String AUTH_CHANNEL_HEADER = "X-Auth-Channel";

    public static McpTransportContext createTransportContext(String accessToken) {
        if (!StringUtils.hasText(accessToken)) {
            return McpTransportContext.EMPTY;
        }
        return McpTransportContext.create(Map.of(ACCESS_TOKEN_KEY, accessToken));
    }

    public static McpTransportContext createDelegatedTransportContext(
            String accessToken,
            String customerSubject,
            String customerEmail,
            String authChannel
    ) {
        Assert.hasText(accessToken, "Service access token must not be blank");
        Assert.hasText(customerSubject, "Delegated customer subject must not be blank");

        Map<String, Object> values = new LinkedHashMap<>();
        values.put(ACCESS_TOKEN_KEY, accessToken);
        values.put(CUSTOMER_SUBJECT_KEY, customerSubject);
        if (StringUtils.hasText(customerEmail)) {
            values.put(CUSTOMER_EMAIL_KEY, customerEmail);
        }
        if (StringUtils.hasText(authChannel)) {
            values.put(AUTH_CHANNEL_KEY, authChannel);
        }
        return McpTransportContext.create(Map.copyOf(values));
    }

    @Bean
    McpClientCustomizer<McpClient.SyncSpec> mcpSyncClientCustomizer() {
        return (connectionName, spec) -> spec.transportContextProvider(this::resolveTransportContext);
    }

    @Bean
    McpSyncHttpClientRequestCustomizer mcpSyncHttpClientRequestCustomizer() {
        return (requestBuilder, method, endpoint, body, context) -> {
            if (context == null) {
                log.warn("No McpTransportContext available for MCP {} request to {}", method, endpoint);
                return;
            }

            Object accessToken = context.get(ACCESS_TOKEN_KEY);
            if (accessToken instanceof String token && StringUtils.hasText(token)) {
                requestBuilder.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
                log.debug("Propagated Bearer JWT to MCP {} {}", method, endpoint);
            } else if (!"DELETE".equalsIgnoreCase(method)) {
                log.warn("No accessToken found in McpTransportContext for MCP {} request to {}", method, endpoint);
            }

            addHeaderIfPresent(requestBuilder, context, CUSTOMER_SUBJECT_KEY, DELEGATED_USER_SUB_HEADER);
            addHeaderIfPresent(requestBuilder, context, CUSTOMER_EMAIL_KEY, DELEGATED_USER_EMAIL_HEADER);
            addHeaderIfPresent(requestBuilder, context, AUTH_CHANNEL_KEY, AUTH_CHANNEL_HEADER);
        };
    }

    McpTransportContext resolveTransportContext() {
        ContextView reactiveContext = ToolCallReactiveContextHolder.getContext();
        if (reactiveContext != null && reactiveContext.hasKey(McpTransportContext.KEY)) {
            Object ctxValue = reactiveContext.get(McpTransportContext.KEY);
            if (ctxValue instanceof McpTransportContext transportContext) {
                return transportContext;
            }
        }

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String token = extractJwtToken(authentication);
        if (StringUtils.hasText(token)) {
            return createTransportContext(token);
        }

        return McpTransportContext.EMPTY;
    }

    private void addHeaderIfPresent(
            java.net.http.HttpRequest.Builder requestBuilder,
            McpTransportContext context,
            String contextKey,
            String headerName
    ) {
        Object value = context.get(contextKey);
        if (value instanceof String stringValue && StringUtils.hasText(stringValue)) {
            requestBuilder.header(headerName, stringValue);
        }
    }

    private String extractJwtToken(Authentication authentication) {
        if (authentication == null) {
            return null;
        }
        if (authentication instanceof JwtAuthenticationToken jwtAuthenticationToken) {
            return jwtAuthenticationToken.getToken().getTokenValue();
        }
        if (authentication.getPrincipal() instanceof Jwt jwt) {
            return jwt.getTokenValue();
        }
        if (authentication.getCredentials() instanceof Jwt jwt) {
            return jwt.getTokenValue();
        }
        return null;
    }
}
