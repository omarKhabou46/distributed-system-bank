package com.enset.chatbotservice.service;

import com.enset.chatbotservice.config.McpClientConfig;
import com.enset.chatbotservice.entity.TelegramAccount;
import io.modelcontextprotocol.common.McpTransportContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.internal.ToolCallReactiveContextHolder;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.security.core.context.SecurityContextHolder;
import reactor.core.publisher.Flux;
import reactor.util.context.ContextView;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ChatBotServiceTest {

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        ToolCallReactiveContextHolder.clearContext();
    }

    @Test
    void chatForTelegramCustomer_propagatesDelegatedTransportContextAndToolContextWithoutSecurityContextHolder() {
        AtomicReference<McpTransportContext> capturedDiscoveryContext = new AtomicReference<>();
        AtomicReference<McpTransportContext> capturedToolExecutionContext = new AtomicReference<>();
        AtomicReference<Map<String, Object>> capturedToolContextMap = new AtomicReference<>();
        AtomicReference<String> capturedSystemPrompt = new AtomicReference<>();

        ToolCallback fakeMcpTool = new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return ToolDefinition.builder()
                        .name("getMyBalance")
                        .description("Returns authenticated customer balance")
                        .inputSchema("{\"type\":\"object\",\"properties\":{}}")
                        .build();
            }

            @Override
            public String call(String toolInput) {
                return call(toolInput, null);
            }

            @Override
            public String call(String toolInput, ToolContext toolContext) {
                ContextView reactiveCtx = ToolCallReactiveContextHolder.getContext();
                if (reactiveCtx != null && reactiveCtx.hasKey(McpTransportContext.KEY)) {
                    capturedToolExecutionContext.set(reactiveCtx.get(McpTransportContext.KEY));
                }
                if (toolContext != null) {
                    capturedToolContextMap.set(toolContext.getContext());
                }
                return "{\"balance\": 12500.00}";
            }
        };

        ToolCallbackProvider toolCallbackProvider = () -> {
            ContextView reactiveCtx = ToolCallReactiveContextHolder.getContext();
            if (reactiveCtx != null && reactiveCtx.hasKey(McpTransportContext.KEY)) {
                capturedDiscoveryContext.set(reactiveCtx.get(McpTransportContext.KEY));
            }
            return new ToolCallback[]{fakeMcpTool};
        };

        ChatModel fakeChatModel = new ToolTriggeringFakeChatModel(capturedSystemPrompt, "getMyBalance");
        ServiceTokenProvider tokenProvider = mock(ServiceTokenProvider.class);
        when(tokenProvider.getAccessToken()).thenReturn("fresh-service-jwt");

        ChatBotService service = new ChatBotService(
                ChatClient.builder(fakeChatModel),
                MessageWindowChatMemory.builder().chatMemoryRepository(new InMemoryChatMemoryRepository()).build(),
                toolCallbackProvider,
                tokenProvider
        );

        TelegramAccount linkedAccount = new TelegramAccount(
                777L,
                "keycloak-sub-alice",
                "alice@ebank.ma",
                Instant.now()
        );

        String response = service.chatForTelegramCustomer("Quel est mon solde ?", "telegram-777", linkedAccount);

        assertThat(response).isEqualTo("Votre solde est de 12500.00 MAD.");
        assertThat(capturedDiscoveryContext.get()).isNotNull();
        assertThat(capturedDiscoveryContext.get().get(McpClientConfig.ACCESS_TOKEN_KEY)).isEqualTo("fresh-service-jwt");
        assertThat(capturedDiscoveryContext.get().get(McpClientConfig.CUSTOMER_SUBJECT_KEY)).isEqualTo("keycloak-sub-alice");

        assertThat(capturedToolExecutionContext.get()).isNotNull();
        assertThat(capturedToolExecutionContext.get().get(McpClientConfig.ACCESS_TOKEN_KEY)).isEqualTo("fresh-service-jwt");
        assertThat(capturedToolExecutionContext.get().get(McpClientConfig.CUSTOMER_SUBJECT_KEY)).isEqualTo("keycloak-sub-alice");
        assertThat(capturedToolExecutionContext.get().get(McpClientConfig.CUSTOMER_EMAIL_KEY)).isEqualTo("alice@ebank.ma");
        assertThat(capturedToolExecutionContext.get().get(McpClientConfig.AUTH_CHANNEL_KEY)).isEqualTo("TELEGRAM");

        assertThat(capturedToolContextMap.get())
                .containsEntry(McpClientConfig.CUSTOMER_SUBJECT_KEY, "keycloak-sub-alice")
                .containsEntry(McpClientConfig.CUSTOMER_EMAIL_KEY, "alice@ebank.ma")
                .containsEntry(McpClientConfig.AUTH_CHANNEL_KEY, "TELEGRAM");

        assertThat(capturedSystemPrompt.get())
                .contains("keycloak-sub-alice")
                .contains("alice@ebank.ma");
    }

    @Test
    void chat_andChatStream_propagateUserJwtInMcpTransportContext() {
        AtomicReference<McpTransportContext> capturedContext = new AtomicReference<>();

        ToolCallbackProvider toolCallbackProvider = () -> {
            ContextView reactiveCtx = ToolCallReactiveContextHolder.getContext();
            if (reactiveCtx != null && reactiveCtx.hasKey(McpTransportContext.KEY)) {
                capturedContext.set(reactiveCtx.get(McpTransportContext.KEY));
            }
            return new ToolCallback[0];
        };

        ChatModel simpleModel = new SimpleFakeChatModel();
        ServiceTokenProvider tokenProvider = mock(ServiceTokenProvider.class);

        ChatBotService service = new ChatBotService(
                ChatClient.builder(simpleModel),
                MessageWindowChatMemory.builder().chatMemoryRepository(new InMemoryChatMemoryRepository()).build(),
                toolCallbackProvider,
                tokenProvider
        );

        String syncAnswer = service.chat("Bonjour", "web-1", "admin-user-jwt");
        assertThat(syncAnswer).isEqualTo("Réponse test");
        assertThat(capturedContext.get()).isNotNull();
        assertThat(capturedContext.get().get(McpClientConfig.ACCESS_TOKEN_KEY)).isEqualTo("admin-user-jwt");

        capturedContext.set(null);
        List<String> streamChunks = service.chatStream("Bonjour", "web-2", "admin-stream-jwt").collectList().block();
        assertThat(streamChunks).containsExactly("Réponse ", "test");
        assertThat(capturedContext.get()).isNotNull();
        assertThat(capturedContext.get().get(McpClientConfig.ACCESS_TOKEN_KEY)).isEqualTo("admin-stream-jwt");
    }

    private static final class SimpleFakeChatModel implements ChatModel {
        @Override
        public ChatResponse call(Prompt prompt) {
            return new ChatResponse(List.of(new Generation(new AssistantMessage("Réponse test"))));
        }

        @Override
        public Flux<ChatResponse> stream(Prompt prompt) {
            return Flux.just(
                    new ChatResponse(List.of(new Generation(new AssistantMessage("Réponse ")))),
                    new ChatResponse(List.of(new Generation(new AssistantMessage("test"))))
            );
        }

        @Override
        public ToolCallingChatOptions getOptions() {
            return ToolCallingChatOptions.builder().build();
        }
    }

    private static final class ToolTriggeringFakeChatModel implements ChatModel {
        private final AtomicReference<String> capturedSystemPrompt;
        private final String toolName;

        private ToolTriggeringFakeChatModel(AtomicReference<String> capturedSystemPrompt, String toolName) {
            this.capturedSystemPrompt = capturedSystemPrompt;
            this.toolName = toolName;
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            throw new UnsupportedOperationException("Expected streaming execution");
        }

        @Override
        public Flux<ChatResponse> stream(Prompt prompt) {
            prompt.getInstructions().stream()
                    .filter(m -> m.getMessageType() == MessageType.SYSTEM)
                    .findFirst()
                    .ifPresent(m -> capturedSystemPrompt.set(m.getText()));

            boolean hasToolResponse = prompt.getInstructions().stream()
                    .anyMatch(m -> m.getMessageType() == MessageType.TOOL);

            if (!hasToolResponse) {
                AssistantMessage toolCallMessage = AssistantMessage.builder()
                        .content("")
                        .toolCalls(List.of(new AssistantMessage.ToolCall("call-1", "function", toolName, "{}")))
                        .build();
                return Flux.just(new ChatResponse(List.of(new Generation(toolCallMessage))));
            }

            return Flux.just(
                    new ChatResponse(List.of(new Generation(new AssistantMessage("Votre solde est de ")))),
                    new ChatResponse(List.of(new Generation(new AssistantMessage("12500.00 MAD."))))
            );
        }

        @Override
        public ToolCallingChatOptions getOptions() {
            return ToolCallingChatOptions.builder().build();
        }
    }
}
