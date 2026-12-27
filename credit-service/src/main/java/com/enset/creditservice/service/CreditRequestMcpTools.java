package com.enset.creditservice.service;

import com.enset.creditservice.entity.CreditRequest;
import com.enset.creditservice.service.CreditRequestService;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

@Component
@RequiredArgsConstructor
public class CreditRequestMcpTools {

    private final CreditRequestService creditRequestService;

    private String getAuthenticatedCustomerEmail() {
        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        if (!(authentication instanceof JwtAuthenticationToken jwtAuth)) {
            throw new IllegalStateException("Authenticated JWT is required");
        }

        String email = jwtAuth.getToken().getClaimAsString("email");

        if (email == null || email.isBlank()) {
            throw new IllegalStateException("Customer email not found in JWT");
        }

        return email;
    }

    @McpTool(
            name = "createCreditRequest",
            description = """
        Creates a credit request for the authenticated customer.

        Parameters:
        - amount: Numeric value (JSON number), never a string.
        - duration: Integer representing the repayment duration in months.
        - reason: String describing the credit purpose.

        Use this tool only after explicit customer confirmation.
        Never ask the customer for their email or customer ID.
        The authenticated customer is identified using the JWT.
        """
    )
    public CreditRequestResult createCreditRequest(
            @McpToolParam(
                description = "Requested credit amount",
                required = true
            )
            BigDecimal amount,

            @McpToolParam(
                description = "Repayment duration in months",
                required = true
            )
            Integer duration,

            @McpToolParam(
                description = "Reason for requesting the credit",
                required = true
            )
            String reason
    ) {

        String customerEmail = getAuthenticatedCustomerEmail();

        CreditRequest request = creditRequestService.createRequest(
                amount,
                duration,
                reason,
                customerEmail
        );

        return new CreditRequestResult(
                request.getReference(),
                request.getAmount(),
                request.getDuration(),
                request.getStatus().name()
        );
    }

    @McpTool(
        name = "getMyCreditRequests",
        description = """
            Retrieves all credit requests belonging to the authenticated
            customer. Never retrieve another customer's requests.
            """
    )
    public List<CreditRequestResult> getMyCreditRequests() {

        String customerEmail = getAuthenticatedCustomerEmail();

        return creditRequestService.getMyRequests(customerEmail)
                .stream()
                .map(request -> new CreditRequestResult(
                        request.getReference(),
                        request.getAmount(),
                        request.getDuration(),
                        request.getStatus().name()
                ))
                .toList();
    }

    public record CreditRequestResult(
            String reference,
            BigDecimal amount,
            Integer duration,
            String status
    ) {}
}
