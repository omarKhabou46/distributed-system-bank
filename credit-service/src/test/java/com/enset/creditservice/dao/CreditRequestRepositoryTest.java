package com.enset.creditservice.dao;

import com.enset.creditservice.entity.CreditRequest;
import com.enset.creditservice.entity.enumiration.CreditRequestChannel;
import com.enset.creditservice.entity.enumiration.CreditRequestStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
class CreditRequestRepositoryTest {

    @Autowired
    private CreditRequestRepository repository;

    @Test
    void filtersCreditRequestsBySubmissionPeriodAndOrdersNewestFirst() {
        CreditRequest older = CreditRequest.builder()
                .reference("CR-OLD00001")
                .customerEmail("client1@ebank.ma")
                .amount(new BigDecimal("10000.00"))
                .duration(12)
                .status(CreditRequestStatus.ACCEPTED)
                .channel(CreditRequestChannel.ANGULAR)
                .createdAt(LocalDateTime.of(2026, 11, 15, 10, 0))
                .decidedAt(LocalDateTime.of(2026, 11, 15, 12, 0))
                .build();

        CreditRequest inRangeTelegram = CreditRequest.builder()
                .reference("CR-MID00002")
                .customerEmail("client1@ebank.ma")
                .amount(new BigDecimal("25000.00"))
                .duration(24)
                .status(CreditRequestStatus.REJECTED)
                .channel(CreditRequestChannel.TELEGRAM)
                .createdAt(LocalDateTime.of(2026, 12, 10, 9, 30))
                .decidedAt(LocalDateTime.of(2026, 12, 10, 10, 0))
                .build();

        CreditRequest newestAngular = CreditRequest.builder()
                .reference("CR-NEW00003")
                .customerEmail("client2@ebank.ma")
                .amount(new BigDecimal("35000.00"))
                .duration(36)
                .status(CreditRequestStatus.PENDING)
                .channel(CreditRequestChannel.ANGULAR)
                .createdAt(LocalDateTime.of(2026, 12, 27, 14, 0))
                .build();

        repository.saveAll(List.of(older, inRangeTelegram, newestAngular));

        List<CreditRequest> decemberOnly = repository.findAllByCreatedAtBetweenOrderByCreatedAtDesc(
                LocalDateTime.of(2026, 12, 1, 0, 0),
                LocalDateTime.of(2026, 12, 31, 23, 59, 59)
        );

        assertThat(decemberOnly)
                .extracting(CreditRequest::getReference)
                .containsExactly("CR-NEW00003", "CR-MID00002");

        List<CreditRequest> fromDec20 = repository.findAllByCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
                LocalDateTime.of(2026, 12, 20, 0, 0)
        );
        assertThat(fromDec20)
                .extracting(CreditRequest::getReference)
                .containsExactly("CR-NEW00003");

        List<CreditRequest> untilNov30 = repository.findAllByCreatedAtLessThanEqualOrderByCreatedAtDesc(
                LocalDateTime.of(2026, 11, 30, 23, 59, 59)
        );
        assertThat(untilNov30)
                .extracting(CreditRequest::getReference)
                .containsExactly("CR-OLD00001");
    }
}
