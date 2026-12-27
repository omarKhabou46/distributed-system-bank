package com.enset.chatbotservice.service;

import com.enset.chatbotservice.config.McpClientConfig;
import io.modelcontextprotocol.common.McpTransportContext;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.Assert;
import reactor.core.publisher.Flux;

@Service
public class ChatBotService {

    private final ChatClient chatClient;

    public ChatBotService(
            ChatClient.Builder chatClient,
            ChatMemory chatMemory,
            ToolCallbackProvider toolCallbackProvider
    ) {
        this.chatClient = chatClient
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
    }

    public String chat(
            String message,
            String conversationId,
            String token
    ) {
        Assert.hasText(token, "JWT access token must not be blank");

        return chatClient
                .prompt()
                .user(message)
                .advisors(advisor -> advisor.param(
                        ChatMemory.CONVERSATION_ID,
                        conversationId
                ))
                .call()
                .content();
    }

    public Flux<String> chatStream(
            String message,
            String conversationId,
            String token
    ) {
        Assert.hasText(token, "JWT access token must not be blank");

        McpTransportContext transportContext = McpClientConfig.createTransportContext(token);

        return chatClient
                .prompt()
                .user(message)
                .advisors(advisor -> advisor.param(
                        ChatMemory.CONVERSATION_ID,
                        conversationId
                ))
                .stream()
                .content()
                .contextWrite(ctx -> ctx.put(McpTransportContext.KEY, transportContext));
    }
}
