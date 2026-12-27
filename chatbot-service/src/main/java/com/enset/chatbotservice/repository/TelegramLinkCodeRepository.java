package com.enset.chatbotservice.repository;

import com.enset.chatbotservice.entity.TelegramLinkCode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface TelegramLinkCodeRepository extends JpaRepository<TelegramLinkCode, Long> {

    Optional<TelegramLinkCode> findByCodeHash(String codeHash);

    List<TelegramLinkCode> findByCustomerSubjectAndUsedFalse(String customerSubject);

    long deleteByExpiresAtBefore(Instant cutoff);
}
