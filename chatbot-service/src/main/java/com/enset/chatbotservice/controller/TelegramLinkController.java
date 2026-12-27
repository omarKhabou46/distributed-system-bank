package com.enset.chatbotservice.controller;

import com.enset.chatbotservice.dto.TelegramLinkResponse;
import com.enset.chatbotservice.dto.TelegramLinkStatusResponse;
import com.enset.chatbotservice.service.TelegramLinkService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/chat-service/telegram")
@RequiredArgsConstructor
public class TelegramLinkController {

    private final TelegramLinkService telegramLinkService;

    @PostMapping("/link")
    public ResponseEntity<TelegramLinkResponse> createTelegramLink(@AuthenticationPrincipal Jwt jwt) {
        String customerSubject = jwt.getSubject();
        String customerEmail = jwt.getClaimAsString("email");
        TelegramLinkResponse response = telegramLinkService.generateLink(customerSubject, customerEmail);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/link/status")
    public ResponseEntity<TelegramLinkStatusResponse> getTelegramLinkStatus(@AuthenticationPrincipal Jwt jwt) {
        TelegramLinkStatusResponse status = telegramLinkService.getLinkStatus(jwt.getSubject());
        return ResponseEntity.ok(status);
    }

    @DeleteMapping("/link")
    public ResponseEntity<Void> unlinkTelegramAccount(@AuthenticationPrincipal Jwt jwt) {
        telegramLinkService.unlinkAccount(jwt.getSubject());
        return ResponseEntity.noContent().build();
    }
}
