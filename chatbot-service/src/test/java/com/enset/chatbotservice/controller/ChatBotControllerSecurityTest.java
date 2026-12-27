package com.enset.chatbotservice.controller;

import com.enset.chatbotservice.config.JwtAuthConverter;
import com.enset.chatbotservice.config.SecurityConfig;
import com.enset.chatbotservice.service.ChatBotService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ChatBotController.class)
@Import({SecurityConfig.class, JwtAuthConverter.class})
class ChatBotControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ChatBotService chatBotService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void chatStream_rejectsUnauthenticatedRequestsWith401() throws Exception {
        mockMvc.perform(get("/api/chat-service/chatStream")
                        .param("message", "hello")
                        .param("conversationId", "test"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void chatStream_rejectsClientRoleWith403() throws Exception {
        mockMvc.perform(get("/api/chat-service/chatStream")
                        .param("message", "hello")
                        .param("conversationId", "client-1")
                        .with(jwt()
                                .jwt(j -> j.claim("realm_access", Map.of("roles", List.of("CLIENT"))))
                                .authorities(new SimpleGrantedAuthority("ROLE_CLIENT"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void chat_rejectsClientRoleWith403() throws Exception {
        mockMvc.perform(get("/api/chat-service/chat")
                        .param("message", "hello")
                        .param("conversationId", "client-1")
                        .with(jwt()
                                .jwt(j -> j.claim("realm_access", Map.of("roles", List.of("CLIENT"))))
                                .authorities(new SimpleGrantedAuthority("ROLE_CLIENT"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void chatStream_allowsAdminRole() throws Exception {
        when(chatBotService.chatStream(anyString(), anyString(), anyString()))
                .thenReturn(Flux.just("Hello ", "Admin"));

        mockMvc.perform(get("/api/chat-service/chatStream")
                        .param("message", "hello")
                        .param("conversationId", "admin-1")
                        .with(jwt()
                                .jwt(j -> j.claim("realm_access", Map.of("roles", List.of("ADMIN"))))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk());
    }

    @Test
    void chat_allowsAdminRole() throws Exception {
        when(chatBotService.chat(anyString(), anyString(), anyString()))
                .thenReturn("Hello Admin");

        mockMvc.perform(get("/api/chat-service/chat")
                        .param("message", "hello")
                        .param("conversationId", "admin-1")
                        .with(jwt()
                                .jwt(j -> j.claim("realm_access", Map.of("roles", List.of("ADMIN"))))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk());
    }
}
