package com.enset.chatbotservice.controller;

import com.enset.chatbotservice.service.ChatBotService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/api/chat-service/admin")
@RequiredArgsConstructor
public class ChatBotController {

    private final ChatBotService chatBotService;

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/chat")
    public ResponseEntity<String> chat(
            @RequestParam String message,
            @RequestParam String conversationId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(
                chatBotService.chat(
                        message,
                        conversationId,
                        jwt.getTokenValue()
                )
        );
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping(value = "/chatStream",
            produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<String> chatStream(
            @RequestParam String message,
            @RequestParam String conversationId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return chatBotService.chatStream(
                message,
                conversationId,
                jwt.getTokenValue()
        );
    }
}