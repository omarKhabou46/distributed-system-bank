package com.enset.creditservice.dao;

import com.enset.creditservice.entity.CreditRequest;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CreditJpaRepo extends JpaRepository<CreditRequest, Long> {
}
