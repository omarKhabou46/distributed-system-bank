package com.enset.creditservice.controller;

import com.enset.creditservice.dto.CreditDashboardDTO;
import com.enset.creditservice.dto.CreditDecisionDTO;
import com.enset.creditservice.dto.CreditRequestDTO;
import com.enset.creditservice.entity.CreditRequest;
import com.enset.creditservice.entity.enumiration.CreditRequestChannel;
import com.enset.creditservice.service.CreditRequestService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.List;

@RestController
@RequestMapping("/api/credit-service")
@RequiredArgsConstructor
public class CreditRequestController {

    private final CreditRequestService creditRequestService;

    // 1. Create a credit request (Angular channel)
    @PreAuthorize("hasRole('CLIENT')")
    @PostMapping
    public ResponseEntity<CreditRequest> createRequest(
            @RequestBody CreditRequestDTO dto,
            @AuthenticationPrincipal Jwt jwt
    ) {
        String customerEmail = jwt.getClaimAsString("email");
        CreditRequest request = creditRequestService.createRequest(
                dto.amount(),
                dto.duration(),
                dto.reason(),
                customerEmail,
                CreditRequestChannel.ANGULAR
        );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(request);
    }

    // 2. Get current client's requests
    @PreAuthorize("hasRole('CLIENT')")
    @GetMapping("/my-requests")
    public ResponseEntity<List<CreditRequest>> getMyRequests(
            @AuthenticationPrincipal Jwt jwt
    ) {
        String customerEmail = jwt.getClaimAsString("email");

        return ResponseEntity.ok(
                creditRequestService.getMyRequests(customerEmail)
        );
    }

    // 3. Advisor dashboard indicators filtered by submission period (both Angular & Telegram channels)
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/dashboard")
    public ResponseEntity<CreditDashboardDTO> getDashboard(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to
    ) {
        LocalDateTime fromDateTime = parsePeriodBound(from, false);
        LocalDateTime toDateTime = parsePeriodBound(to, true);

        return ResponseEntity.ok(
                creditRequestService.getDashboard(fromDateTime, toDateTime)
        );
    }

    // 4. Get a request by reference (Advisor or owning Client only)
    @PreAuthorize("hasAnyRole('ADMIN', 'CLIENT')")
    @GetMapping("/{reference}")
    public ResponseEntity<CreditRequest> getByReference(
            @PathVariable String reference,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication
    ) {
        CreditRequest request = creditRequestService.getByReference(reference);

        boolean isAdmin = authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));

        if (!isAdmin) {
            String callerEmail = jwt != null ? jwt.getClaimAsString("email") : null;
            if (!StringUtils.hasText(callerEmail)
                    || !callerEmail.equalsIgnoreCase(request.getCustomerEmail())) {
                throw new AccessDeniedException("You are not authorized to access this credit request");
            }
        }

        return ResponseEntity.ok(request);
    }

    // 5. Get all requests (Advisor), optionally filtered by submission period
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping
    public ResponseEntity<List<CreditRequest>> getAllRequests(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to
    ) {
        LocalDateTime fromDateTime = parsePeriodBound(from, false);
        LocalDateTime toDateTime = parsePeriodBound(to, true);

        return ResponseEntity.ok(
                creditRequestService.getAllRequests(fromDateTime, toDateTime)
        );
    }

    // 6. Accept or reject a request (Advisor only)
    @PreAuthorize("hasRole('ADMIN')")
    @PatchMapping("/{reference}/decision")
    public ResponseEntity<CreditRequest> makeDecision(
            @PathVariable String reference,
            @RequestBody CreditDecisionDTO dto
    ) {
        CreditRequest request = creditRequestService.makeDecision(
                reference,
                dto.status(),
                dto.reason()
        );

        return ResponseEntity.ok(request);
    }

    private LocalDateTime parsePeriodBound(String rawValue, boolean endOfDay) {
        if (!StringUtils.hasText(rawValue)) {
            return null;
        }

        String trimmed = rawValue.trim();

        try {
            LocalDate date = LocalDate.parse(trimmed);
            return endOfDay ? date.atTime(LocalTime.MAX) : date.atStartOfDay();
        } catch (DateTimeParseException ignored) {
            // Try ISO date-time formats below
        }

        try {
            return LocalDateTime.parse(trimmed);
        } catch (DateTimeParseException ignored) {
            // Try offset / instant formats below
        }

        try {
            return OffsetDateTime.parse(trimmed)
                    .atZoneSameInstant(ZoneId.systemDefault())
                    .toLocalDateTime();
        } catch (DateTimeParseException ignored) {
            // Try UTC Instant format below
        }

        try {
            return Instant.parse(trimmed)
                    .atZone(ZoneId.systemDefault())
                    .toLocalDateTime();
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException(
                    "Invalid date format for '" + trimmed + "'. Expected ISO date (YYYY-MM-DD) or ISO date-time."
            );
        }
    }
}
