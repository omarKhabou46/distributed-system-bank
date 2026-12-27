package com.enset.creditservice.dao;

import com.enset.creditservice.entity.CreditRequest;
import com.enset.creditservice.entity.enumiration.CreditRequestStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CreditRequestRepository
        extends JpaRepository<CreditRequest, Long> {

    Optional<CreditRequest> findByReference(String reference);

    List<CreditRequest> findAllByCustomerEmail(String customerEmail);
    
    List<CreditRequest> findByStatus(CreditRequestStatus status);

    boolean existsByReference(String reference);

}