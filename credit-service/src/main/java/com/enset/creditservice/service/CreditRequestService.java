package com.enset.creditservice.service;

import com.enset.creditservice.dao.CreditRequestRepository;
import com.enset.creditservice.entity.CreditRequest;
import com.enset.creditservice.entity.enumiration.CreditRequestChannel;
import com.enset.creditservice.entity.enumiration.CreditRequestStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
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

        return repository.findAllByCustomerEmail(customerEmail);
    }

    @Transactional(readOnly = true)
    public CreditRequest getByReference(String reference) {
        return repository.findByReference(reference)
                .orElseThrow(() ->
                        new RuntimeException(
                                "Credit request not found: " + reference
                        )
                );
    }

    @Transactional(readOnly = true)
    public List<CreditRequest> getAllRequests() {
        return repository.findAll();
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

    private String generateReference() {
        return "CR-" + UUID.randomUUID()
                .toString()
                .substring(0, 8)
                .toUpperCase();
    }
}
