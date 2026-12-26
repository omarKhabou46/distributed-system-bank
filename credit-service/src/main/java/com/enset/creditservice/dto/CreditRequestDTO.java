package com.enset.creditservice.dto;

import java.math.BigDecimal;

public record CreditRequestDTO(
        BigDecimal amount,
        Integer duration,
        String clientId,
        String reason
) {}