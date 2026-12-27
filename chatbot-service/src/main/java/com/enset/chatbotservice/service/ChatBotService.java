package com.enset.chatbotservice.service;

import com.enset.chatbotservice.config.McpClientConfig;
import com.enset.chatbotservice.entity.TelegramAccount;
import io.modelcontextprotocol.common.McpTransportContext;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.model.tool.internal.ToolCallReactiveContextHolder;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

@Service
public class ChatBotService {

    private static final String TELEGRAM_CHANNEL = "TELEGRAM";

    private final ChatClient chatClient;
    private final ChatClient publicChatClient;
    private final ChatClient telegramAuthenticatedChatClient;
    private final ServiceTokenProvider serviceTokenProvider;

    public ChatBotService(
            ChatClient.Builder chatClientBuilder,
            ChatMemory chatMemory,
            ToolCallbackProvider toolCallbackProvider,
            ServiceTokenProvider serviceTokenProvider
    ) {
        this.serviceTokenProvider = serviceTokenProvider;

        this.chatClient = chatClientBuilder.clone()
                .defaultAdvisors(
                        MessageChatMemoryAdvisor.builder(chatMemory).build()
                )
                .defaultTools(toolCallbackProvider)
                .defaultSystem("""
                        Vous êtes un assistant qui se charge de répondre
                        aux questions de l'utilisateur à propos des clients
                        et des comptes bancaires.

                        En fonction du contexte fourni.
                        Si aucun contexte n'est fourni, répondez :
                        JE NE SAIS PAS.
                        """)
                .build();

        this.publicChatClient = chatClientBuilder.clone()
                .defaultAdvisors(
                        MessageChatMemoryAdvisor.builder(chatMemory).build()
                )
                .defaultSystem("""
                        Vous êtes l'assistant bancaire E-Bank sur Telegram.
                        L'utilisateur n'a pas encore associé son compte E-Bank sécurisé.
                        Vous pouvez répondre aux questions générales et aider l'utilisateur,
                        mais vous n'avez accès à aucune donnée bancaire personnelle (clients, soldes, comptes).
                        Si l'utilisateur demande des informations personnelles ou bancaires,
                        invitez-le à associer son compte depuis son espace E-Bank.
                        """)
                .build();

        this.telegramAuthenticatedChatClient = chatClientBuilder.clone()
                .defaultAdvisors(
                        MessageChatMemoryAdvisor.builder(chatMemory).build()
                )
                .defaultTools(toolCallbackProvider)
                .defaultSystem("""
                        Vous êtes l'assistant bancaire sécurisé E-Bank sur Telegram.
                        Le client est authentifié avec son identité E-Bank vérifiée :
                        - Identifiant client (subject) : {customerSubject}
                        - Email client : {customerEmail}

                        Règles de sécurité strictes :
                        - Utilisez uniquement les outils disponibles pour répondre aux demandes concernant CE client authentifié.
                        - Ne divulguez jamais d'informations appartenant à un autre client, même si l'utilisateur le demande.
                        - Ne demandez jamais de mot de passe, code PIN ou jeton JWT sur Telegram.
                        - Si les outils ne retournent aucune information pertinente, indiquez clairement que vous ne disposez pas de cette information.
                        """)
                .build();
    }

    public String chat(
            String message,
            String conversationId,
            String token
    ) {
        Assert.hasText(token, "JWT access token must not be blank");

        return collectStream(chatStream(message, conversationId, token));
    }

    public String chatWithoutTools(
            String message,
            String conversationId
    ) {
        return publicChatClient
                .prompt()
                .user(message)
                .advisors(advisor -> advisor.param(
                        ChatMemory.CONVERSATION_ID,
                        conversationId
                ))
                .call()
                .content();
    }

    public String chatForTelegramCustomer(
            String message,
            String conversationId,
            TelegramAccount telegramAccount
    ) {
        Assert.notNull(telegramAccount, "Linked TelegramAccount must not be null");
        Assert.hasText(telegramAccount.getCustomerSubject(), "Linked customer subject must not be blank");

        String serviceAccessToken = serviceTokenProvider.getAccessToken();
        String customerSubject = telegramAccount.getCustomerSubject();
        String customerEmail = telegramAccount.getCustomerEmail();

        McpTransportContext transportContext = McpClientConfig.createDelegatedTransportContext(
                serviceAccessToken,
                customerSubject,
                customerEmail,
                TELEGRAM_CHANNEL
        );

        Map<String, Object> toolContext = new LinkedHashMap<>();
        toolContext.put(McpClientConfig.CUSTOMER_SUBJECT_KEY, customerSubject);
        if (StringUtils.hasText(customerEmail)) {
            toolContext.put(McpClientConfig.CUSTOMER_EMAIL_KEY, customerEmail);
        }
        toolContext.put(McpClientConfig.AUTH_CHANNEL_KEY, TELEGRAM_CHANNEL);

        String displayEmail = StringUtils.hasText(customerEmail) ? customerEmail : "non renseigné";

        Flux<String> responseFlux = streamWithTransportContext(
                telegramAuthenticatedChatClient,
                message,
                conversationId,
                transportContext,
                Map.copyOf(toolContext),
                system -> system
                        .param("customerSubject", customerSubject)
                        .param("customerEmail", displayEmail)
        );

        return collectStream(responseFlux);
    }

    public Flux<String> chatStream(
            String message,
            String conversationId,
            String token
    ) {
        Assert.hasText(token, "JWT access token must not be blank");

        McpTransportContext transportContext = McpClientConfig.createTransportContext(token);

        return streamWithTransportContext(
                chatClient,
                message,
                conversationId,
                transportContext,
                Map.of(),
                null
        );
    }

    private Flux<String> streamWithTransportContext(
            ChatClient client,
            String message,
            String conversationId,
            McpTransportContext transportContext,
            Map<String, Object> toolContext,
            Consumer<ChatClient.PromptSystemSpec> systemCustomizer
    ) {
        return Flux.deferContextual(ctx -> {
                    ToolCallReactiveContextHolder.setContext(ctx);
                    try {
                        ChatClient.ChatClientRequestSpec promptSpec = client
                                .prompt()
                                .user(message)
                                .advisors(advisor -> advisor.param(
                                        ChatMemory.CONVERSATION_ID,
                                        conversationId
                                ));

                        if (systemCustomizer != null) {
                            promptSpec = promptSpec.system(systemCustomizer);
                        }
                        if (toolContext != null && !toolContext.isEmpty()) {
                            promptSpec = promptSpec.toolContext(toolContext);
                        }

                        return promptSpec.stream().content();
                    } finally {
                        ToolCallReactiveContextHolder.clearContext();
                    }
                })
                .contextWrite(ctx -> ctx.put(McpTransportContext.KEY, transportContext));
    }

    private String collectStream(Flux<String> stream) {
        List<String> chunks = stream.collectList().block();
        if (chunks == null || chunks.isEmpty()) {
            return "";
        }
        return String.join("", chunks);
    }
}
