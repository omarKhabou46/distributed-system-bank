
package com.enset.creditservice.controller;

import com.enset.creditservice.dto.CreditDecisionDTO;
import com.enset.creditservice.dto.CreditRequestDTO;
import com.enset.creditservice.entity.CreditRequest;
import com.enset.creditservice.service.CreditRequestService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/credit-service")
@RequiredArgsConstructor
public class CreditRequestController {

    private final CreditRequestService creditRequestService;

    // 1. Create a credit request
    @PreAuthorize("hasRole('CLIENT')")
    @PostMapping
    public ResponseEntity<CreditRequest> createRequest(
            @RequestBody CreditRequestDTO dto, @AuthenticationPrincipal Jwt jwt
    ) {

        String customerEmail = jwt.getClaimAsString("email");
        CreditRequest request = creditRequestService.createRequest(
                dto.amount(),
                dto.duration(),
                dto.reason(),
                customerEmail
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

    // 3. Get a request by reference
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/{reference}")
    public ResponseEntity<CreditRequest> getByReference(
            @PathVariable String reference
    ) {
        return ResponseEntity.ok(
                creditRequestService.getByReference(reference)
        );
    }

    // 4. Get all requests (Advisor)
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping
    public ResponseEntity<List<CreditRequest>> getAllRequests() {
        return ResponseEntity.ok(
                creditRequestService.getAllRequests()
        );
    }

    // 5. Accept or reject a request
    @PreAuthorize("hasRole('ADMIN')")
    @PatchMapping("/{reference}/decision")
    public ResponseEntity<CreditRequest> makeDecision(
            @PathVariable String reference,
            @RequestBody CreditDecisionDTO dto
    ) {
        System.out.println("reference con : " + reference + "   " + dto );
        CreditRequest request = creditRequestService.makeDecision(
                reference,
                dto.status(),
                dto.reason()
        );

        return ResponseEntity.ok(request);
    }
}
