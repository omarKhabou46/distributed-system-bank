package com.enset.creditservice.service;

import com.enset.creditservice.dao.CreditRequestRepository;
import com.enset.creditservice.dto.CreditDashboardDTO;
import com.enset.creditservice.entity.CreditRequest;
import com.enset.creditservice.entity.enumiration.CreditRequestChannel;
import com.enset.creditservice.entity.enumiration.CreditRequestStatus;
import com.enset.creditservice.exception.CreditRequestNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CreditRequestService {

    private final CreditRequestRepository repository;
    private final Clock clock;

    @Transactional
    public CreditRequest createRequest(
            BigDecimal amount,
            Integer duration,
            String reason,
            String customerEmail
    ) {
        return createRequest(amount, duration, reason, customerEmail, CreditRequestChannel.ANGULAR);
    }

    @Transactional
    public CreditRequest createRequest(
            BigDecimal amount,
            Integer duration,
            String reason,
            String customerEmail,
            CreditRequestChannel channel
    ) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException(
                    "Credit amount must be greater than zero"
            );
        }

        if (duration == null || duration <= 0) {
            throw new IllegalArgumentException(
                    "Credit duration must be greater than zero"
            );
        }

        if (customerEmail == null || customerEmail.isBlank()) {
            throw new IllegalArgumentException(
                    "Client email is required"
            );
        }

        CreditRequest request = new CreditRequest();
        request.setReference(generateReference());
        request.setCustomerEmail(customerEmail.trim());
        request.setAmount(amount);
        request.setDuration(duration);
        request.setReasonOfCustomer(reason);
        request.setStatus(CreditRequestStatus.PENDING);
        request.setChannel(channel != null ? channel : CreditRequestChannel.ANGULAR);
        request.setCreatedAt(LocalDateTime.now(clock));

        return repository.save(request);
    }

    @Transactional(readOnly = true)
    public List<CreditRequest> getMyRequests(String customerEmail) {
        if (customerEmail == null || customerEmail.isBlank()) {
            throw new IllegalArgumentException(
                    "Client email is required"
            );
        }

        return repository.findAllByCustomerEmailOrderByCreatedAtDesc(customerEmail);
    }

    @Transactional(readOnly = true)
    public CreditRequest getByReference(String reference) {
        return repository.findByReference(reference)
                .orElseThrow(() -> new CreditRequestNotFoundException(reference));
    }

    @Transactional(readOnly = true)
    public List<CreditRequest> getAllRequests() {
        return getAllRequests(null, null);
    }

    @Transactional(readOnly = true)
    public List<CreditRequest> getAllRequests(LocalDateTime from, LocalDateTime to) {
        validatePeriodRange(from, to);

        if (from != null && to != null) {
            return repository.findAllByCreatedAtBetweenOrderByCreatedAtDesc(from, to);
        }
        if (from != null) {
            return repository.findAllByCreatedAtGreaterThanEqualOrderByCreatedAtDesc(from);
        }
        if (to != null) {
            return repository.findAllByCreatedAtLessThanEqualOrderByCreatedAtDesc(to);
        }
        return repository.findAllByOrderByCreatedAtDesc();
    }

    @Transactional(readOnly = true)
    public CreditDashboardDTO getDashboard(LocalDateTime from, LocalDateTime to) {
        List<CreditRequest> requests = getAllRequests(from, to);

        long pendingCount = 0;
        long acceptedCount = 0;
        long rejectedCount = 0;
        long angularCount = 0;
        long telegramCount = 0;
        BigDecimal totalRequestedAmount = BigDecimal.ZERO;

        double totalDelaySeconds = 0.0;
        long delaySampleCount = 0;

        for (CreditRequest request : requests) {
            CreditRequestStatus status = request.getStatus();
            if (status == CreditRequestStatus.ACCEPTED) {
                acceptedCount++;
            } else if (status == CreditRequestStatus.REJECTED) {
                rejectedCount++;
            } else {
                pendingCount++;
            }

            if (request.getChannel() == CreditRequestChannel.TELEGRAM) {
                telegramCount++;
            } else {
                angularCount++;
            }

            if (request.getAmount() != null) {
                totalRequestedAmount = totalRequestedAmount.add(request.getAmount());
            }

            boolean processed = status == CreditRequestStatus.ACCEPTED || status == CreditRequestStatus.REJECTED;
            if (processed && request.getCreatedAt() != null && request.getDecidedAt() != null) {
                long delayMillis = Math.max(0L, Duration.between(request.getCreatedAt(), request.getDecidedAt()).toMillis());
                totalDelaySeconds += delayMillis / 1000.0;
                delaySampleCount++;
            }
        }

        long processedCount = acceptedCount + rejectedCount;
        Double avgDelaySeconds = delaySampleCount > 0
                ? roundTwoDecimals(totalDelaySeconds / delaySampleCount)
                : null;
        Double avgDelayMinutes = avgDelaySeconds != null
                ? roundTwoDecimals(avgDelaySeconds / 60.0)
                : null;

        return new CreditDashboardDTO(
                requests.size(),
                pendingCount,
                acceptedCount,
                rejectedCount,
                processedCount,
                avgDelaySeconds,
                avgDelayMinutes,
                totalRequestedAmount,
                angularCount,
                telegramCount,
                from,
                to
        );
    }

    @Transactional
    public CreditRequest makeDecision(
            String reference,
            CreditRequestStatus status,
            String reason
    ) {
        CreditRequest request = getByReference(reference);

        if (request.getStatus() != CreditRequestStatus.PENDING) {
            throw new IllegalStateException(
                    "This credit request has already been processed"
            );
        }

        if (status != CreditRequestStatus.ACCEPTED &&
                status != CreditRequestStatus.REJECTED) {
            throw new IllegalArgumentException(
                    "Decision must be ACCEPTED or REJECTED"
            );
        }

        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException(
                    "A decision reason is required"
            );
        }

        request.setStatus(status);
        request.setReasonOfBank(reason.trim());
        request.setDecidedAt(LocalDateTime.now(clock));
        return repository.save(request);
    }

    private void validatePeriodRange(LocalDateTime from, LocalDateTime to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException(
                    "Start date ('from') must be before or equal to end date ('to')"
            );
        }
    }

    private double roundTwoDecimals(double value) {
        return BigDecimal.valueOf(value)
                .setScale(2, RoundingMode.HALF_UP)
                .doubleValue();
    }

    private String generateReference() {
        return "CR-" + UUID.randomUUID()
                .toString()
                .substring(0, 8)
                .toUpperCase();
    }
}
