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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
class TelegramLinkServiceIntegrationTest {

    @Autowired
    private TelegramAccountRepository telegramAccountRepository;

    @Autowired
    private TelegramLinkCodeRepository telegramLinkCodeRepository;

    private MutableClock clock;
    private TelegramLinkService service;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-12-27T15:00:00Z"));
        TelegramLinkProperties properties = new TelegramLinkProperties(300L, 300_000L, 24L);
        service = new TelegramLinkService(
                telegramAccountRepository,
                telegramLinkCodeRepository,
                properties,
                clock,
                "bank_moy_agent_bot"
        );
    }

    @Test
    void generateLink_andCompleteLink_persistsAssociationAndInvalidatesCode() {
        TelegramLinkResponse response = service.generateLink("sub-alice", "alice@ebank.ma");

        assertThat(response.telegramLink()).startsWith("https://t.me/bank_moy_agent_bot?start=");
        assertThat(response.expiresInSeconds()).isEqualTo(300L);
        assertThat(response.expiresAt()).isEqualTo(Instant.parse("2026-12-27T15:05:00Z"));

        String rawCode = extractCode(response.telegramLink());
        assertThat(rawCode).matches("^[A-Za-z0-9_-]{32}$");

        // Raw code must never be stored directly; only its SHA-256 hash is persisted.
        List<TelegramLinkCode> savedCodes = telegramLinkCodeRepository.findAll();
        assertThat(savedCodes).hasSize(1);
        assertThat(savedCodes.getFirst().getCodeHash()).isNotEqualTo(rawCode).hasSize(64);
        assertThat(savedCodes.getFirst().isUsed()).isFalse();

        TelegramAccount linked = service.completeLink(rawCode, 1001L);

        assertThat(linked.getId()).isNotNull();
        assertThat(linked.getTelegramChatId()).isEqualTo(1001L);
        assertThat(linked.getCustomerSubject()).isEqualTo("sub-alice");
        assertThat(linked.getCustomerEmail()).isEqualTo("alice@ebank.ma");
        assertThat(linked.getLinkedAt()).isEqualTo(Instant.parse("2026-12-27T15:00:00Z"));

        assertThat(service.findLinkedAccount(1001L)).isPresent();
        TelegramLinkStatusResponse status = service.getLinkStatus("sub-alice");
        assertThat(status.linked()).isTrue();
        assertThat(status.customerEmail()).isEqualTo("alice@ebank.ma");

        // Reusing the same code must fail with CODE_ALREADY_USED.
        assertThatThrownBy(() -> service.completeLink(rawCode, 1002L))
                .isInstanceOf(TelegramLinkException.class)
                .extracting(ex -> ((TelegramLinkException) ex).getErrorCode())
                .isEqualTo(TelegramLinkErrorCode.CODE_ALREADY_USED);
    }

    @Test
    void generateLink_invalidatesPreviousPendingCodeForSameCustomer() {
        String firstCode = extractCode(service.generateLink("sub-alice", "alice@ebank.ma").telegramLink());
        String secondCode = extractCode(service.generateLink("sub-alice", "alice@ebank.ma").telegramLink());

        assertThat(firstCode).isNotEqualTo(secondCode);

        assertThatThrownBy(() -> service.completeLink(firstCode, 1001L))
                .isInstanceOf(TelegramLinkException.class)
                .extracting(ex -> ((TelegramLinkException) ex).getErrorCode())
                .isEqualTo(TelegramLinkErrorCode.CODE_ALREADY_USED);

        TelegramAccount linked = service.completeLink(secondCode, 1001L);
        assertThat(linked.getCustomerSubject()).isEqualTo("sub-alice");
    }

    @Test
    void completeLink_rejectsInvalidOrMalformedCode() {
        assertThatThrownBy(() -> service.completeLink("unknown-code", 1001L))
                .isInstanceOf(TelegramLinkException.class)
                .extracting(ex -> ((TelegramLinkException) ex).getErrorCode())
                .isEqualTo(TelegramLinkErrorCode.INVALID_CODE);

        assertThatThrownBy(() -> service.completeLink("bad code with spaces!", 1001L))
                .isInstanceOf(TelegramLinkException.class)
                .extracting(ex -> ((TelegramLinkException) ex).getErrorCode())
                .isEqualTo(TelegramLinkErrorCode.INVALID_CODE);
    }

    @Test
    void completeLink_rejectsExpiredCode() {
        String rawCode = extractCode(service.generateLink("sub-alice", "alice@ebank.ma").telegramLink());

        clock.advance(Duration.ofSeconds(301));

        assertThatThrownBy(() -> service.completeLink(rawCode, 1001L))
                .isInstanceOf(TelegramLinkException.class)
                .extracting(ex -> ((TelegramLinkException) ex).getErrorCode())
                .isEqualTo(TelegramLinkErrorCode.CODE_EXPIRED);
    }

    @Test
    void completeLink_rejectsTelegramChatAlreadyLinkedToAnotherCustomer() {
        String aliceCode = extractCode(service.generateLink("sub-alice", "alice@ebank.ma").telegramLink());
        service.completeLink(aliceCode, 1001L);

        String bobCode = extractCode(service.generateLink("sub-bob", "bob@ebank.ma").telegramLink());

        assertThatThrownBy(() -> service.completeLink(bobCode, 1001L))
                .isInstanceOf(TelegramLinkException.class)
                .extracting(ex -> ((TelegramLinkException) ex).getErrorCode())
                .isEqualTo(TelegramLinkErrorCode.TELEGRAM_ALREADY_LINKED);
    }

    @Test
    void completeLink_rejectsCustomerAlreadyLinkedToAnotherTelegramChat() {
        String firstCode = extractCode(service.generateLink("sub-alice", "alice@ebank.ma").telegramLink());
        // Simulate an already-linked customer attempting to redeem an unused code from another Telegram chat
        telegramAccountRepository.saveAndFlush(
                new TelegramAccount(1001L, "sub-alice", "alice@ebank.ma", clock.instant())
        );

        assertThatThrownBy(() -> service.completeLink(firstCode, 2002L))
                .isInstanceOf(TelegramLinkException.class)
                .extracting(ex -> ((TelegramLinkException) ex).getErrorCode())
                .isEqualTo(TelegramLinkErrorCode.CUSTOMER_ALREADY_LINKED);
    }

    @Test
    void generateLink_rejectsCustomerAlreadyLinked() {
        String rawCode = extractCode(service.generateLink("sub-alice", "alice@ebank.ma").telegramLink());
        service.completeLink(rawCode, 1001L);

        assertThatThrownBy(() -> service.generateLink("sub-alice", "alice@ebank.ma"))
                .isInstanceOf(TelegramLinkException.class)
                .extracting(ex -> ((TelegramLinkException) ex).getErrorCode())
                .isEqualTo(TelegramLinkErrorCode.CUSTOMER_ALREADY_LINKED);
    }

    @Test
    void unlinkAccount_removesAssociationAndAllowsRelinking() {
        String rawCode = extractCode(service.generateLink("sub-alice", "alice@ebank.ma").telegramLink());
        service.completeLink(rawCode, 1001L);

        service.unlinkAccount("sub-alice");

        assertThat(service.findLinkedAccount(1001L)).isEmpty();
        assertThat(service.getLinkStatus("sub-alice").linked()).isFalse();

        String newCode = extractCode(service.generateLink("sub-alice", "alice@ebank.ma").telegramLink());
        TelegramAccount relinked = service.completeLink(newCode, 2002L);
        assertThat(relinked.getTelegramChatId()).isEqualTo(2002L);
    }

    @Test
    void purgeExpiredCodes_deletesOnlyCodesOlderThanRetentionWindow() {
        service.generateLink("sub-old", "old@ebank.ma");
        clock.advance(Duration.ofHours(25));
        service.generateLink("sub-recent", "recent@ebank.ma");

        long purged = service.purgeExpiredCodes();

        assertThat(purged).isEqualTo(1L);
        assertThat(telegramLinkCodeRepository.count()).isEqualTo(1L);
    }

    private String extractCode(String telegramLink) {
        return telegramLink.substring(telegramLink.indexOf("?start=") + "?start=".length());
    }

    private static final class MutableClock extends Clock {
        private Instant current;

        private MutableClock(Instant initial) {
            this.current = initial;
        }

        void advance(Duration duration) {
            this.current = this.current.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }
}
