package com.enset.chatbotservice.telegram;

import com.enset.chatbotservice.entity.TelegramAccount;
import com.enset.chatbotservice.exception.ServiceTokenException;
import com.enset.chatbotservice.exception.TelegramLinkErrorCode;
import com.enset.chatbotservice.exception.TelegramLinkException;
import com.enset.chatbotservice.service.ChatBotService;
import com.enset.chatbotservice.service.TelegramLinkService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.telegram.telegrambots.meta.api.objects.Chat;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TelegramBotTest {

    @Test
    void onUpdateReceived_handlesStartCommandWhenUnlinkedWithoutCallingChatBotService() {
        ChatBotService chatBotService = mock(ChatBotService.class);
        TelegramLinkService telegramLinkService = mock(TelegramLinkService.class);
        when(telegramLinkService.findLinkedAccount(42L)).thenReturn(Optional.empty());
        List<String> sentMessages = new ArrayList<>();
        TelegramBot bot = testableBot(chatBotService, telegramLinkService, sentMessages);

        bot.onUpdateReceived(textUpdate(42L, "/start"));

        verifyNoInteractions(chatBotService);
        assertThat(sentMessages).hasSize(1);
        assertThat(sentMessages.getFirst()).contains("Bienvenue sur E-Bank");
    }

    @Test
    void onUpdateReceived_handlesStartCommandWhenAlreadyLinked() {
        ChatBotService chatBotService = mock(ChatBotService.class);
        TelegramLinkService telegramLinkService = mock(TelegramLinkService.class);
        TelegramAccount account = new TelegramAccount(42L, "sub-123", "client@ebank.ma", Instant.now());
        when(telegramLinkService.findLinkedAccount(42L)).thenReturn(Optional.of(account));
        List<String> sentMessages = new ArrayList<>();
        TelegramBot bot = testableBot(chatBotService, telegramLinkService, sentMessages);

        bot.onUpdateReceived(textUpdate(42L, "/start"));

        verifyNoInteractions(chatBotService);
        assertThat(sentMessages).hasSize(1);
        assertThat(sentMessages.getFirst()).contains("déjà associé");
    }

    @Test
    void onUpdateReceived_handlesStartWithTemporaryCodeAndConfirmsLink() {
        ChatBotService chatBotService = mock(ChatBotService.class);
        TelegramLinkService telegramLinkService = mock(TelegramLinkService.class);
        TelegramAccount linked = new TelegramAccount(42L, "sub-123", "client@ebank.ma", Instant.now());
        when(telegramLinkService.completeLink("VALID_CODE_123", 42L)).thenReturn(linked);
        List<String> sentMessages = new ArrayList<>();
        TelegramBot bot = testableBot(chatBotService, telegramLinkService, sentMessages);

        bot.onUpdateReceived(textUpdate(42L, "/start VALID_CODE_123"));

        verify(telegramLinkService).completeLink("VALID_CODE_123", 42L);
        verifyNoInteractions(chatBotService);
        assertThat(sentMessages).hasSize(1);
        assertThat(sentMessages.getFirst())
                .contains("associé avec succès")
                .contains("client@ebank.ma");
    }

    @Test
    void onUpdateReceived_handlesStartWithBotMentionAndTemporaryCode() {
        ChatBotService chatBotService = mock(ChatBotService.class);
        TelegramLinkService telegramLinkService = mock(TelegramLinkService.class);
        TelegramAccount linked = new TelegramAccount(42L, "sub-123", null, Instant.now());
        when(telegramLinkService.completeLink("CODE_ABC", 42L)).thenReturn(linked);
        List<String> sentMessages = new ArrayList<>();
        TelegramBot bot = testableBot(chatBotService, telegramLinkService, sentMessages);

        bot.onUpdateReceived(textUpdate(42L, "/start@bank_moy_agent_bot CODE_ABC"));

        verify(telegramLinkService).completeLink("CODE_ABC", 42L);
        assertThat(sentMessages).hasSize(1);
        assertThat(sentMessages.getFirst()).contains("associé avec succès");
    }

    @Test
    void onUpdateReceived_sendsClearErrorWhenLinkCodeIsExpiredOrInvalid() {
        ChatBotService chatBotService = mock(ChatBotService.class);
        TelegramLinkService telegramLinkService = mock(TelegramLinkService.class);
        when(telegramLinkService.completeLink("EXPIRED_CODE", 42L))
                .thenThrow(new TelegramLinkException(
                        TelegramLinkErrorCode.CODE_EXPIRED,
                        HttpStatus.GONE,
                        "Ce code d'association a expiré."
                ));
        List<String> sentMessages = new ArrayList<>();
        TelegramBot bot = testableBot(chatBotService, telegramLinkService, sentMessages);

        bot.onUpdateReceived(textUpdate(42L, "/start EXPIRED_CODE"));

        verifyNoInteractions(chatBotService);
        assertThat(sentMessages).containsExactly("Ce code d'association a expiré.");
    }

    @Test
    void onUpdateReceived_callsChatWithoutToolsForUnlinkedRegularMessages() {
        ChatBotService chatBotService = mock(ChatBotService.class);
        TelegramLinkService telegramLinkService = mock(TelegramLinkService.class);
        when(telegramLinkService.findLinkedAccount(42L)).thenReturn(Optional.empty());
        when(chatBotService.chatWithoutTools("Bonjour", "telegram-42"))
                .thenReturn("Bonjour ! Comment puis-je vous aider ?");
        List<String> sentMessages = new ArrayList<>();
        TelegramBot bot = testableBot(chatBotService, telegramLinkService, sentMessages);

        bot.onUpdateReceived(textUpdate(42L, "Bonjour"));

        verify(chatBotService).chatWithoutTools("Bonjour", "telegram-42");
        assertThat(sentMessages).containsExactly("Bonjour ! Comment puis-je vous aider ?");
    }

    @Test
    void onUpdateReceived_callsChatForTelegramCustomerForLinkedRegularMessages() {
        ChatBotService chatBotService = mock(ChatBotService.class);
        TelegramLinkService telegramLinkService = mock(TelegramLinkService.class);
        TelegramAccount linked = new TelegramAccount(42L, "sub-123", "client@ebank.ma", Instant.now());
        when(telegramLinkService.findLinkedAccount(42L)).thenReturn(Optional.of(linked));
        when(chatBotService.chatForTelegramCustomer("Quel est mon solde ?", "telegram-42", linked))
                .thenReturn("Votre solde actuel est de 15 000 MAD.");
        List<String> sentMessages = new ArrayList<>();
        TelegramBot bot = testableBot(chatBotService, telegramLinkService, sentMessages);

        bot.onUpdateReceived(textUpdate(42L, "Quel est mon solde ?"));

        verify(chatBotService).chatForTelegramCustomer("Quel est mon solde ?", "telegram-42", linked);
        assertThat(sentMessages).containsExactly("Votre solde actuel est de 15 000 MAD.");
    }

    @Test
    void onUpdateReceived_handlesServiceTokenExceptionGracefullyForLinkedUsers() {
        ChatBotService chatBotService = mock(ChatBotService.class);
        TelegramLinkService telegramLinkService = mock(TelegramLinkService.class);
        TelegramAccount linked = new TelegramAccount(42L, "sub-123", "client@ebank.ma", Instant.now());
        when(telegramLinkService.findLinkedAccount(42L)).thenReturn(Optional.of(linked));
        when(chatBotService.chatForTelegramCustomer("Mon solde ?", "telegram-42", linked))
                .thenThrow(new ServiceTokenException("Keycloak unreachable"));
        List<String> sentMessages = new ArrayList<>();
        TelegramBot bot = testableBot(chatBotService, telegramLinkService, sentMessages);

        bot.onUpdateReceived(textUpdate(42L, "Mon solde ?"));

        assertThat(sentMessages).hasSize(1);
        assertThat(sentMessages.getFirst()).contains("momentanément indisponible");
    }

    @Test
    void registerTelegramBot_skipsRegistrationWhenTokenIsBlank() {
        ChatBotService chatBotService = mock(ChatBotService.class);
        TelegramLinkService telegramLinkService = mock(TelegramLinkService.class);
        TelegramBot bot = new TelegramBot("", "bank_moy_agent_bot", chatBotService, telegramLinkService);

        bot.registerTelegramBot();

        assertThat(bot.getBotUsername()).isEqualTo("bank_moy_agent_bot");
    }

    private TelegramBot testableBot(
            ChatBotService chatBotService,
            TelegramLinkService telegramLinkService,
            List<String> sentMessages
    ) {
        return new TelegramBot("test-token", "bank_moy_agent_bot", chatBotService, telegramLinkService) {
            @Override
            protected void sendTypingAction(Long chatId) {
                // no-op in unit test
            }

            @Override
            protected void sendMessage(Long chatId, String text) {
                sentMessages.add(text);
            }
        };
    }

    private Update textUpdate(Long chatId, String text) {
        Chat chat = new Chat();
        chat.setId(chatId);
        Message message = new Message();
        message.setChat(chat);
        message.setText(text);
        Update update = new Update();
        update.setMessage(message);
        return update;
    }
}
