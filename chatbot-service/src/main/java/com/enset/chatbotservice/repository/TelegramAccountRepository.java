package com.enset.chatbotservice.repository;

import com.enset.chatbotservice.entity.TelegramAccount;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TelegramAccountRepository extends JpaRepository<TelegramAccount, Long> {

    Optional<TelegramAccount> findByTelegramChatId(Long telegramChatId);

    Optional<TelegramAccount> findByCustomerSubject(String customerSubject);

    boolean existsByTelegramChatId(Long telegramChatId);

    boolean existsByCustomerSubject(String customerSubject);

    long deleteByCustomerSubject(String customerSubject);
}
