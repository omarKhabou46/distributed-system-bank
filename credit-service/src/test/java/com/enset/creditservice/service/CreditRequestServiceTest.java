package com.enset.creditservice.service;

import com.enset.creditservice.dao.CreditRequestRepository;
import com.enset.creditservice.dto.CreditDashboardDTO;
import com.enset.creditservice.entity.CreditRequest;
import com.enset.creditservice.entity.enumiration.CreditRequestChannel;
import com.enset.creditservice.entity.enumiration.CreditRequestStatus;
import com.enset.creditservice.exception.CreditRequestNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreditRequestServiceTest {

    @Mock
    private CreditRequestRepository repository;

    private Clock fixedClock;
    private CreditRequestService service;

    @BeforeEach
    void setUp() {
        fixedClock = Clock.fixed(Instant.parse("2026-12-27T12:00:00Z"), ZoneOffset.UTC);
        service = new CreditRequestService(repository, fixedClock);
    }

    @Test
    void createRequest_recordsChannelCreatedAtAndPendingStatus() {
        when(repository.save(any(CreditRequest.class))).thenAnswer(inv -> inv.getArgument(0));

        CreditRequest created = service.createRequest(
                new BigDecimal("25000.00"),
                24,
                "Home improvement",
                "client1@ebank.ma",
                CreditRequestChannel.TELEGRAM
        );

        assertThat(created.getReference()).startsWith("CR-");
        assertThat(created.getStatus()).isEqualTo(CreditRequestStatus.PENDING);
        assertThat(created.getChannel()).isEqualTo(CreditRequestChannel.TELEGRAM);
        assertThat(created.getCreatedAt()).isEqualTo(LocalDateTime.of(2026, 12, 27, 12, 0));
        assertThat(created.getDecidedAt()).isNull();
    }

    @Test
    void makeDecision_setsDecidedAtAndPreventsSecondDecision() {
        CreditRequest pending = CreditRequest.builder()
                .id(1L)
                .reference("CR-ABC12345")
                .customerEmail("client1@ebank.ma")
                .amount(new BigDecimal("15000.00"))
                .duration(12)
                .status(CreditRequestStatus.PENDING)
                .channel(CreditRequestChannel.TELEGRAM)
                .createdAt(LocalDateTime.of(2026, 12, 27, 10, 0))
                .build();

        when(repository.findByReference("CR-ABC12345")).thenReturn(Optional.of(pending));
        when(repository.save(any(CreditRequest.class))).thenAnswer(inv -> inv.getArgument(0));

        CreditRequest decided = service.makeDecision("CR-ABC12345", CreditRequestStatus.ACCEPTED, "Good score");

        assertThat(decided.getStatus()).isEqualTo(CreditRequestStatus.ACCEPTED);
        assertThat(decided.getReasonOfBank()).isEqualTo("Good score");
        assertThat(decided.getDecidedAt()).isEqualTo(LocalDateTime.of(2026, 12, 27, 12, 0));

        assertThatThrownBy(() -> service.makeDecision("CR-ABC12345", CreditRequestStatus.REJECTED, "Changed mind"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("already been processed");
    }

    @Test
    void getByReference_throwsNotFoundExceptionWhenMissing() {
        when(repository.findByReference("CR-UNKNOWN")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getByReference("CR-UNKNOWN"))
                .isInstanceOf(CreditRequestNotFoundException.class)
                .hasMessageContaining("CR-UNKNOWN");
    }

    @Test
    void getDashboard_consolidatesAngularAndTelegramChannelsAndComputesAverageDelayForProcessedOnly() {
        CreditRequest angularAccepted = CreditRequest.builder()
                .id(1L)
                .reference("CR-ANG00001")
                .customerEmail("client1@ebank.ma")
                .amount(new BigDecimal("40000.00"))
                .duration(24)
                .status(CreditRequestStatus.ACCEPTED)
                .channel(CreditRequestChannel.ANGULAR)
                .createdAt(LocalDateTime.of(2026, 12, 25, 10, 0, 0))
                .decidedAt(LocalDateTime.of(2026, 12, 25, 11, 0, 0)) // 3600s
                .build();

        CreditRequest telegramRejected = CreditRequest.builder()
                .id(2L)
                .reference("CR-TEL00002")
                .customerEmail("client1@ebank.ma")
                .amount(new BigDecimal("20000.00"))
                .duration(12)
                .status(CreditRequestStatus.REJECTED)
                .channel(CreditRequestChannel.TELEGRAM)
                .createdAt(LocalDateTime.of(2026, 12, 26, 10, 0, 0))
                .decidedAt(LocalDateTime.of(2026, 12, 26, 12, 0, 0)) // 7200s
                .build();

        CreditRequest telegramPending = CreditRequest.builder()
                .id(3L)
                .reference("CR-TEL00003")
                .customerEmail("client2@ebank.ma")
                .amount(new BigDecimal("10000.00"))
                .duration(6)
                .status(CreditRequestStatus.PENDING)
                .channel(CreditRequestChannel.TELEGRAM)
                .createdAt(LocalDateTime.of(2026, 12, 27, 9, 0, 0))
                .decidedAt(null)
                .build();

        when(repository.findAllByOrderByCreatedAtDesc())
                .thenReturn(List.of(telegramPending, telegramRejected, angularAccepted));

        CreditDashboardDTO dashboard = service.getDashboard(null, null);

        assertThat(dashboard.totalRequests()).isEqualTo(3);
        assertThat(dashboard.pendingCount()).isEqualTo(1);
        assertThat(dashboard.acceptedCount()).isEqualTo(1);
        assertThat(dashboard.rejectedCount()).isEqualTo(1);
        assertThat(dashboard.processedCount()).isEqualTo(2);
        assertThat(dashboard.angularCount()).isEqualTo(1);
        assertThat(dashboard.telegramCount()).isEqualTo(2);
        assertThat(dashboard.totalRequestedAmount()).isEqualByComparingTo("70000.00");
        // Average of 3600s and 7200s = 5400s (90 minutes)
        assertThat(dashboard.averageProcessingDelaySeconds()).isEqualTo(5400.0);
        assertThat(dashboard.averageProcessingDelayMinutes()).isEqualTo(90.0);
    }

    @Test
    void getDashboard_returnsNullAverageDelayWhenOnlyPendingOrEmpty() {
        CreditRequest pending = CreditRequest.builder()
                .id(1L)
                .reference("CR-PEND0001")
                .customerEmail("client1@ebank.ma")
                .amount(new BigDecimal("5000.00"))
                .duration(6)
                .status(CreditRequestStatus.PENDING)
                .channel(CreditRequestChannel.ANGULAR)
                .createdAt(LocalDateTime.of(2026, 12, 27, 9, 0, 0))
                .build();

        when(repository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(pending));

        CreditDashboardDTO dashboard = service.getDashboard(null, null);

        assertThat(dashboard.totalRequests()).isEqualTo(1);
        assertThat(dashboard.pendingCount()).isEqualTo(1);
        assertThat(dashboard.processedCount()).isZero();
        assertThat(dashboard.averageProcessingDelaySeconds()).isNull();
        assertThat(dashboard.averageProcessingDelayMinutes()).isNull();
    }

    @Test
    void getDashboard_delegatesPeriodQueriesAndRejectsInvertedRange() {
        LocalDateTime from = LocalDateTime.of(2026, 12, 1, 0, 0);
        LocalDateTime to = LocalDateTime.of(2026, 12, 27, 23, 59, 59);

        when(repository.findAllByCreatedAtBetweenOrderByCreatedAtDesc(from, to)).thenReturn(List.of());

        CreditDashboardDTO dashboard = service.getDashboard(from, to);
        assertThat(dashboard.fromDate()).isEqualTo(from);
        assertThat(dashboard.toDate()).isEqualTo(to);
        verify(repository).findAllByCreatedAtBetweenOrderByCreatedAtDesc(from, to);

        assertThatThrownBy(() -> service.getDashboard(to, from))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("before or equal");
    }
}
