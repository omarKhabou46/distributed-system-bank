package com.enset.chatbotservice.service;

import com.enset.chatbotservice.config.TelegramLinkProperties;
import com.enset.chatbotservice.dto.TelegramLinkResponse;
import com.enset.chatbotservice.dto.TelegramLinkStatusResponse;
import com.enset.chatbotservice.entity.TelegramAccount;
import com.enset.chatbotservice.entity.TelegramLinkCode;
import com.enset.chatbotservice.exception.TelegramLinkErrorCode;
import com.enset.chatbotservice.exception.TelegramLinkException;
import com.enset.chatbotservice.repository.TelegramAccountRepository;
import com.enset.chatbotservice.repository.TelegramLinkCodeRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

@Service
@Slf4j
public class TelegramLinkService {

    private static final int CODE_NUM_BYTES = 24; // 192 bits of entropy -> 32 Base64URL chars (<= 64 Telegram limit)
    private static final Pattern TELEGRAM_START_PAYLOAD_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");

    private final TelegramAccountRepository telegramAccountRepository;
    private final TelegramLinkCodeRepository telegramLinkCodeRepository;
    private final TelegramLinkProperties properties;
    private final Clock clock;
    private final String botUsername;
    private final SecureRandom secureRandom = new SecureRandom();

    public TelegramLinkService(
            TelegramAccountRepository telegramAccountRepository,
            TelegramLinkCodeRepository telegramLinkCodeRepository,
            TelegramLinkProperties properties,
            Clock clock,
            @Value("${telegram.username:}") String botUsername
    ) {
        this.telegramAccountRepository = telegramAccountRepository;
        this.telegramLinkCodeRepository = telegramLinkCodeRepository;
        this.properties = properties;
        this.clock = clock;
        this.botUsername = normalizeBotUsername(botUsername);
    }

    @Transactional
    public TelegramLinkResponse generateLink(String customerSubject, String customerEmail) {
        if (!StringUtils.hasText(customerSubject)) {
            throw new TelegramLinkException(
                    TelegramLinkErrorCode.INVALID_IDENTITY,
                    HttpStatus.BAD_REQUEST,
                    "Identité client introuvable dans le jeton d'authentification."
            );
        }

        if (!StringUtils.hasText(botUsername)) {
            throw new TelegramLinkException(
                    TelegramLinkErrorCode.BOT_NOT_CONFIGURED,
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Le bot Telegram n'est pas configuré sur le serveur."
            );
        }

        if (telegramAccountRepository.existsByCustomerSubject(customerSubject)) {
            throw new TelegramLinkException(
                    TelegramLinkErrorCode.CUSTOMER_ALREADY_LINKED,
                    HttpStatus.CONFLICT,
                    "Votre compte E-Bank est déjà associé à un compte Telegram."
            );
        }

        Instant now = Instant.now(clock);
        invalidatePendingCodes(customerSubject, now);

        String rawCode = generateSecureCode();
        String codeHash = hashCode(rawCode);
        long ttlSeconds = properties.codeTtlSeconds();
        Instant expiresAt = now.plusSeconds(ttlSeconds);

        TelegramLinkCode linkCode = new TelegramLinkCode(
                codeHash,
                customerSubject,
                normalizeOptionalEmail(customerEmail),
                now,
                expiresAt
        );
        telegramLinkCodeRepository.save(linkCode);

        String telegramLink = "https://t.me/" + botUsername + "?start=" + rawCode;
        log.info("Generated single-use Telegram link code for customer subject '{}' (expiresAt={})", customerSubject, expiresAt);

        return new TelegramLinkResponse(telegramLink, expiresAt, ttlSeconds);
    }

    @Transactional
    public TelegramAccount completeLink(String rawCode, Long telegramChatId) {
        if (telegramChatId == null || !StringUtils.hasText(rawCode)) {
            throw new TelegramLinkException(
                    TelegramLinkErrorCode.INVALID_CODE,
                    HttpStatus.BAD_REQUEST,
                    "Code d'association invalide. Veuillez générer un nouveau lien depuis votre espace E-Bank."
            );
        }

        String trimmedCode = rawCode.trim();
        if (!TELEGRAM_START_PAYLOAD_PATTERN.matcher(trimmedCode).matches()) {
            throw new TelegramLinkException(
                    TelegramLinkErrorCode.INVALID_CODE,
                    HttpStatus.BAD_REQUEST,
                    "Code d'association invalide. Veuillez générer un nouveau lien depuis votre espace E-Bank."
            );
        }

        String codeHash = hashCode(trimmedCode);
        TelegramLinkCode linkCode = telegramLinkCodeRepository.findByCodeHash(codeHash)
                .orElseThrow(() -> new TelegramLinkException(
                        TelegramLinkErrorCode.INVALID_CODE,
                        HttpStatus.BAD_REQUEST,
                        "Ce code d'association est invalide. Veuillez générer un nouveau lien depuis votre espace E-Bank."
                ));

        if (linkCode.isUsed()) {
            throw new TelegramLinkException(
                    TelegramLinkErrorCode.CODE_ALREADY_USED,
                    HttpStatus.CONFLICT,
                    "Ce code d'association a déjà été utilisé. Veuillez en générer un nouveau depuis votre espace E-Bank."
            );
        }

        Instant now = Instant.now(clock);
        if (linkCode.isExpired(now)) {
            throw new TelegramLinkException(
                    TelegramLinkErrorCode.CODE_EXPIRED,
                    HttpStatus.GONE,
                    "Ce code d'association a expiré. Veuillez générer un nouveau lien depuis votre espace E-Bank."
            );
        }

        String customerSubject = linkCode.getCustomerSubject();

        Optional<TelegramAccount> existingByChatId = telegramAccountRepository.findByTelegramChatId(telegramChatId);
        if (existingByChatId.isPresent()) {
            if (existingByChatId.get().getCustomerSubject().equals(customerSubject)) {
                throw new TelegramLinkException(
                        TelegramLinkErrorCode.ALREADY_LINKED_TO_SAME_ACCOUNT,
                        HttpStatus.CONFLICT,
                        "Votre compte Telegram est déjà associé à ce compte E-Bank."
                );
            }
            throw new TelegramLinkException(
                    TelegramLinkErrorCode.TELEGRAM_ALREADY_LINKED,
                    HttpStatus.CONFLICT,
                    "Ce compte Telegram est déjà associé à un autre compte E-Bank."
            );
        }

        Optional<TelegramAccount> existingBySubject = telegramAccountRepository.findByCustomerSubject(customerSubject);
        if (existingBySubject.isPresent()) {
            if (existingBySubject.get().getTelegramChatId().equals(telegramChatId)) {
                throw new TelegramLinkException(
                        TelegramLinkErrorCode.ALREADY_LINKED_TO_SAME_ACCOUNT,
                        HttpStatus.CONFLICT,
                        "Votre compte Telegram est déjà associé à ce compte E-Bank."
                );
            }
            throw new TelegramLinkException(
                    TelegramLinkErrorCode.CUSTOMER_ALREADY_LINKED,
                    HttpStatus.CONFLICT,
                    "Ce compte E-Bank est déjà associé à un autre compte Telegram."
            );
        }

        linkCode.markUsed(now);
        telegramLinkCodeRepository.saveAndFlush(linkCode);

        TelegramAccount telegramAccount = new TelegramAccount(
                telegramChatId,
                customerSubject,
                linkCode.getCustomerEmail(),
                now
        );
        TelegramAccount saved = telegramAccountRepository.saveAndFlush(telegramAccount);
        log.info("Linked Telegram chatId {} to customer subject '{}'", telegramChatId, customerSubject);
        return saved;
    }

    @Transactional(readOnly = true)
    public Optional<TelegramAccount> findLinkedAccount(Long telegramChatId) {
        if (telegramChatId == null) {
            return Optional.empty();
        }
        return telegramAccountRepository.findByTelegramChatId(telegramChatId);
    }

    @Transactional(readOnly = true)
    public TelegramLinkStatusResponse getLinkStatus(String customerSubject) {
        if (!StringUtils.hasText(customerSubject)) {
            throw new TelegramLinkException(
                    TelegramLinkErrorCode.INVALID_IDENTITY,
                    HttpStatus.BAD_REQUEST,
                    "Identité client introuvable dans le jeton d'authentification."
            );
        }

        return telegramAccountRepository.findByCustomerSubject(customerSubject)
                .map(account -> new TelegramLinkStatusResponse(
                        true,
                        account.getCustomerEmail(),
                        account.getLinkedAt()
                ))
                .orElseGet(TelegramLinkStatusResponse::unlinked);
    }

    @Transactional
    public void unlinkAccount(String customerSubject) {
        if (!StringUtils.hasText(customerSubject)) {
            throw new TelegramLinkException(
                    TelegramLinkErrorCode.INVALID_IDENTITY,
                    HttpStatus.BAD_REQUEST,
                    "Identité client introuvable dans le jeton d'authentification."
            );
        }

        long deleted = telegramAccountRepository.deleteByCustomerSubject(customerSubject);
        if (deleted == 0) {
            throw new TelegramLinkException(
                    TelegramLinkErrorCode.LINK_NOT_FOUND,
                    HttpStatus.NOT_FOUND,
                    "Aucun compte Telegram n'est actuellement associé à votre compte E-Bank."
            );
        }

        invalidatePendingCodes(customerSubject, Instant.now(clock));
        log.info("Unlinked Telegram account for customer subject '{}'", customerSubject);
    }

    @Scheduled(fixedDelayString = "${telegram.link.cleanup-interval-ms:300000}")
    @Transactional
    public long purgeExpiredCodes() {
        Instant cutoff = Instant.now(clock).minus(Duration.ofHours(properties.expiredRetentionHours()));
        long deleted = telegramLinkCodeRepository.deleteByExpiresAtBefore(cutoff);
        if (deleted > 0) {
            log.debug("Purged {} expired Telegram link code(s) older than {}", deleted, cutoff);
        }
        return deleted;
    }

    private void invalidatePendingCodes(String customerSubject, Instant now) {
        List<TelegramLinkCode> pendingCodes = telegramLinkCodeRepository.findByCustomerSubjectAndUsedFalse(customerSubject);
        if (pendingCodes.isEmpty()) {
            return;
        }
        pendingCodes.forEach(code -> code.markUsed(now));
        telegramLinkCodeRepository.saveAll(pendingCodes);
    }

    private String generateSecureCode() {
        byte[] randomBytes = new byte[CODE_NUM_BYTES];
        secureRandom.nextBytes(randomBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    }

    static String hashCode(String rawCode) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(rawCode.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }

    private static String normalizeBotUsername(String username) {
        if (!StringUtils.hasText(username)) {
            return "";
        }
        String trimmed = username.trim();
        return trimmed.startsWith("@") ? trimmed.substring(1) : trimmed;
    }

    private static String normalizeOptionalEmail(String email) {
        return StringUtils.hasText(email) ? email.trim() : null;
    }
}
