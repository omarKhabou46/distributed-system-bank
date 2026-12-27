package com.enset.creditservice.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CreditDashboardDTO(
        long totalRequests,
        long pendingCount,
        long acceptedCount,
        long rejectedCount,
        long processedCount,
        Double averageProcessingDelaySeconds,
        Double averageProcessingDelayMinutes,
        BigDecimal totalRequestedAmount,
        long angularCount,
        long telegramCount,
        LocalDateTime fromDate,
        LocalDateTime toDate
) {}
