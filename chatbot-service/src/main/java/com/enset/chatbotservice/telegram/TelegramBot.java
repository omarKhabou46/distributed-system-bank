package com.enset.chatbotservice.telegram;

import com.enset.chatbotservice.entity.TelegramAccount;
import com.enset.chatbotservice.exception.ServiceTokenException;
import com.enset.chatbotservice.exception.TelegramLinkException;
import com.enset.chatbotservice.service.ChatBotService;
import com.enset.chatbotservice.service.TelegramLinkService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.telegram.telegrambots.bots.TelegramLongPollingBot;
import org.telegram.telegrambots.meta.TelegramBotsApi;
import org.telegram.telegrambots.meta.api.methods.ActionType;
import org.telegram.telegrambots.meta.api.methods.send.SendChatAction;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.generics.BotSession;
import org.telegram.telegrambots.updatesreceivers.DefaultBotSession;

import java.util.Optional;

@Component
@Slf4j
public class TelegramBot extends TelegramLongPollingBot {

    private static final int TELEGRAM_MAX_MESSAGE_LENGTH = 4096;

    private final String username;
    private final ChatBotService chatBotService;
    private final TelegramLinkService telegramLinkService;
    private BotSession botSession;

    public TelegramBot(
            @Value("${telegram.token:}") String token,
            @Value("${telegram.username:}") String username,
            ChatBotService chatBotService,
            TelegramLinkService telegramLinkService
    ) {
        super(token);
        this.username = username;
        this.chatBotService = chatBotService;
        this.telegramLinkService = telegramLinkService;
    }

    @PostConstruct
    public void registerTelegramBot() {
        if (!StringUtils.hasText(getBotToken()) || !StringUtils.hasText(username)) {
            log.warn("Telegram bot disabled: telegram.token or telegram.username is not configured");
            return;
        }

        try {
            TelegramBotsApi api = new TelegramBotsApi(DefaultBotSession.class);
            this.botSession = api.registerBot(this);
            log.info("Telegram bot '{}' registered successfully", username);
        } catch (TelegramApiException e) {
            throw new IllegalStateException("Unable to register Telegram bot", e);
        }
    }

    @PreDestroy
    public void stopTelegramBot() {
        if (this.botSession != null && this.botSession.isRunning()) {
            this.botSession.stop();
            log.info("Telegram bot '{}' stopped", username);
        }
    }

    @Override
    public void onUpdateReceived(Update update) {
        if (!update.hasMessage() || !update.getMessage().hasText()) {
            return;
        }

        Long chatId = update.getMessage().getChatId();
        String message = update.getMessage().getText().trim();

        try {
            sendTypingAction(chatId);

            if (isStartCommand(message)) {
                handleStartCommand(chatId, message);
                return;
            }

            String conversationId = "telegram-" + chatId;
            Optional<TelegramAccount> linkedAccount = telegramLinkService.findLinkedAccount(chatId);

            String answer;
            if (linkedAccount.isPresent()) {
                answer = chatBotService.chatForTelegramCustomer(message, conversationId, linkedAccount.get());
            } else {
                answer = chatBotService.chatWithoutTools(message, conversationId);
            }

            if (!StringUtils.hasText(answer)) {
                answer = "Je n'ai pas pu générer de réponse pour le moment.";
            } else if (answer.length() > TELEGRAM_MAX_MESSAGE_LENGTH) {
                answer = answer.substring(0, TELEGRAM_MAX_MESSAGE_LENGTH - 3) + "...";
            }

            sendMessage(chatId, answer);

        } catch (ServiceTokenException e) {
            log.error("Unable to obtain technical OAuth2 token for Telegram chatId {}", chatId, e);
            sendMessage(
                    chatId,
                    "Votre compte E-Bank est bien associé, mais le service bancaire sécurisé " +
                            "est momentanément indisponible. Veuillez réessayer plus tard."
            );
        } catch (Exception e) {
            log.error("Error processing Telegram message from chatId {}", chatId, e);
            sendMessage(chatId, "Une erreur est survenue. Veuillez réessayer.");
        }
    }

    private void handleStartCommand(Long chatId, String message) {
        String[] parts = message.split("\\s+", 2);
        if (parts.length == 1) {
            Optional<TelegramAccount> linkedAccount = telegramLinkService.findLinkedAccount(chatId);
            if (linkedAccount.isPresent()) {
                sendMessage(
                        chatId,
                        "Bienvenue sur E-Bank !\n\n" +
                                "Votre compte Telegram est déjà associé à votre compte E-Bank.\n" +
                                "Vous pouvez poser vos questions bancaires directement ici."
                );
            } else {
                sendMessage(
                        chatId,
                        "Bienvenue sur E-Bank !\n\n" +
                                "Je suis votre assistant bancaire.\n" +
                                "Pour associer votre compte, connectez-vous " +
                                "à votre espace E-Bank et cliquez sur le lien d'association Telegram."
                );
            }
            return;
        }

        String temporaryCode = parts[1].trim();
        if (temporaryCode.contains(" ") || temporaryCode.contains("\t") || temporaryCode.contains("\n")) {
            sendMessage(
                    chatId,
                    "Code d'association invalide. Veuillez utiliser le lien généré depuis votre espace E-Bank."
            );
            return;
        }

        try {
            TelegramAccount linked = telegramLinkService.completeLink(temporaryCode, chatId);
            String emailLine = StringUtils.hasText(linked.getCustomerEmail())
                    ? "\nCompte : " + linked.getCustomerEmail()
                    : "";
            sendMessage(
                    chatId,
                    "Votre compte Telegram a été associé avec succès à votre compte E-Bank !" +
                            emailLine +
                            "\n\nVous pouvez maintenant consulter vos informations et poser vos questions bancaires ici."
            );
        } catch (TelegramLinkException e) {
            log.warn("Telegram link failed for chatId {} with code {}: {}", chatId, e.getErrorCode(), e.getMessage());
            sendMessage(chatId, e.getMessage());
        } catch (OptimisticLockingFailureException | DataIntegrityViolationException e) {
            log.warn("Concurrent Telegram link conflict for chatId {}", chatId, e);
            sendMessage(
                    chatId,
                    "Ce code d'association a déjà été utilisé ou ce compte est déjà associé. " +
                            "Veuillez vérifier votre espace E-Bank ou générer un nouveau lien."
            );
        }
    }

    private boolean isStartCommand(String message) {
        if (!StringUtils.hasText(message)) {
            return false;
        }
        String firstToken = message.split("\\s+", 2)[0];
        if (firstToken.equalsIgnoreCase("/start")) {
            return true;
        }
        if (StringUtils.hasText(username)) {
            String normalizedBot = username.startsWith("@") ? username.substring(1) : username;
            return firstToken.equalsIgnoreCase("/start@" + normalizedBot);
        }
        return false;
    }

    protected void sendTypingAction(Long chatId) throws TelegramApiException {
        SendChatAction action = new SendChatAction();
        action.setChatId(chatId);
        action.setAction(ActionType.TYPING);
        execute(action);
    }

    protected void sendMessage(Long chatId, String text) {
        SendMessage message = new SendMessage(String.valueOf(chatId), text);
        try {
            execute(message);
        } catch (TelegramApiException e) {
            log.error("Unable to send Telegram message", e);
        }
    }

    @Override
    public String getBotUsername() {
        return username;
    }
}
