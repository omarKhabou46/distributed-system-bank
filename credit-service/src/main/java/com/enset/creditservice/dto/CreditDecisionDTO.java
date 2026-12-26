package com.enset.creditservice.dto;

import com.enset.creditservice.entity.enumiration.CreditRequestStatus;

public record CreditDecisionDTO(
        CreditRequestStatus status,
        String reason
) {}