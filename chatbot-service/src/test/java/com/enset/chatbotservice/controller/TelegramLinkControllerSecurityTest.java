package com.enset.chatbotservice.controller;

import com.enset.chatbotservice.config.JwtAuthConverter;
import com.enset.chatbotservice.config.SecurityConfig;
import com.enset.chatbotservice.dto.TelegramLinkResponse;
import com.enset.chatbotservice.dto.TelegramLinkStatusResponse;
import com.enset.chatbotservice.exception.GlobalExceptionHandler;
import com.enset.chatbotservice.exception.TelegramLinkErrorCode;
import com.enset.chatbotservice.exception.TelegramLinkException;
import com.enset.chatbotservice.service.TelegramLinkService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TelegramLinkController.class)
@Import({SecurityConfig.class, JwtAuthConverter.class, GlobalExceptionHandler.class})
class TelegramLinkControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TelegramLinkService telegramLinkService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void createTelegramLink_rejectsUnauthenticatedRequestsWith401() throws Exception {
        mockMvc.perform(post("/api/telegram/link"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void createTelegramLink_usesJwtSubjectAndEmailAndIgnoresForgedRequestBody() throws Exception {
        Instant expiresAt = Instant.parse("2026-12-27T15:05:00Z");
        when(telegramLinkService.generateLink("real-keycloak-sub", "real@ebank.ma"))
                .thenReturn(new TelegramLinkResponse(
                        "https://t.me/bank_moy_agent_bot?start=SECURE_CODE_123",
                        expiresAt,
                        300L
                ));

        mockMvc.perform(post("/api/telegram/link")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerSubject\":\"forged-sub\",\"customerEmail\":\"forged@evil.com\"}")
                        .with(jwt()
                                .jwt(j -> j
                                        .subject("real-keycloak-sub")
                                        .claim("email", "real@ebank.ma")
                                        .claim("realm_access", Map.of("roles", List.of("CLIENT"))))
                                .authorities(new SimpleGrantedAuthority("ROLE_CLIENT"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.telegramLink").value("https://t.me/bank_moy_agent_bot?start=SECURE_CODE_123"))
                .andExpect(jsonPath("$.expiresInSeconds").value(300));

        verify(telegramLinkService).generateLink("real-keycloak-sub", "real@ebank.ma");
    }

    @Test
    void createTelegramLink_returns409WhenCustomerAlreadyLinked() throws Exception {
        when(telegramLinkService.generateLink("sub-already-linked", "client@ebank.ma"))
                .thenThrow(new TelegramLinkException(
                        TelegramLinkErrorCode.CUSTOMER_ALREADY_LINKED,
                        HttpStatus.CONFLICT,
                        "Votre compte E-Bank est déjà associé à un compte Telegram."
                ));

        mockMvc.perform(post("/api/telegram/link")
                        .with(jwt()
                                .jwt(j -> j
                                        .subject("sub-already-linked")
                                        .claim("email", "client@ebank.ma"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CLIENT"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CUSTOMER_ALREADY_LINKED"));
    }

    @Test
    void getTelegramLinkStatus_returnsStatusForAuthenticatedUser() throws Exception {
        Instant linkedAt = Instant.parse("2026-12-27T14:30:00Z");
        when(telegramLinkService.getLinkStatus("sub-client-1"))
                .thenReturn(new TelegramLinkStatusResponse(true, "client@ebank.ma", linkedAt));

        mockMvc.perform(get("/api/telegram/link/status")
                        .with(jwt()
                                .jwt(j -> j.subject("sub-client-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CLIENT"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linked").value(true))
                .andExpect(jsonPath("$.customerEmail").value("client@ebank.ma"));
    }

    @Test
    void unlinkTelegramAccount_returns204WhenUnlinkedAnd404WhenNotLinked() throws Exception {
        doNothing().when(telegramLinkService).unlinkAccount("sub-linked");

        mockMvc.perform(delete("/api/telegram/link")
                        .with(jwt()
                                .jwt(j -> j.subject("sub-linked"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CLIENT"))))
                .andExpect(status().isNoContent());

        doThrow(new TelegramLinkException(
                TelegramLinkErrorCode.LINK_NOT_FOUND,
                HttpStatus.NOT_FOUND,
                "Aucun compte Telegram associé."
        )).when(telegramLinkService).unlinkAccount("sub-unlinked");

        mockMvc.perform(delete("/api/telegram/link")
                        .with(jwt()
                                .jwt(j -> j.subject("sub-unlinked"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CLIENT"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LINK_NOT_FOUND"));
    }
}
