package com.enset.creditservice.dao;

import com.enset.creditservice.entity.CreditRequest;
import com.enset.creditservice.entity.enumiration.CreditRequestStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface CreditRequestRepository
        extends JpaRepository<CreditRequest, Long> {

    Optional<CreditRequest> findByReference(String reference);

    List<CreditRequest> findAllByCustomerEmail(String customerEmail);

    List<CreditRequest> findAllByCustomerEmailOrderByCreatedAtDesc(String customerEmail);

    List<CreditRequest> findAllByOrderByCreatedAtDesc();

    List<CreditRequest> findAllByCreatedAtGreaterThanEqualOrderByCreatedAtDesc(LocalDateTime from);

    List<CreditRequest> findAllByCreatedAtLessThanEqualOrderByCreatedAtDesc(LocalDateTime to);

    List<CreditRequest> findAllByCreatedAtBetweenOrderByCreatedAtDesc(LocalDateTime from, LocalDateTime to);

    List<CreditRequest> findByStatus(CreditRequestStatus status);

    boolean existsByReference(String reference);
}
