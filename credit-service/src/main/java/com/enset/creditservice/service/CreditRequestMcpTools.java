package com.enset.creditservice.service;

import com.enset.creditservice.entity.CreditRequest;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.math.BigDecimal;
import java.util.List;

@Component
@RequiredArgsConstructor
public class CreditRequestMcpTools {

    private static final String DELEGATED_USER_SUB_HEADER = "X-Delegated-User-Sub";
    private static final String DELEGATED_USER_EMAIL_HEADER = "X-Delegated-User-Email";
    private static final String AUTH_CHANNEL_HEADER = "X-Auth-Channel";
    private static final String TELEGRAM_CHANNEL = "TELEGRAM";

    private final CreditRequestService creditRequestService;

    @Value("${credit.mcp.trusted-chatbot-client-id:chatbot-service}")
    private String trustedChatbotClientId;

    private String getAuthenticatedCustomerEmail() {
        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        if (!(authentication instanceof JwtAuthenticationToken jwtAuth)) {
            throw new IllegalStateException("Authenticated JWT is required");
        }

        Jwt jwt = jwtAuth.getToken();

        // 1. Cas délégation Telegram via le compte de service chatbot-service
        if (isTrustedChatbotService(jwt)) {
            HttpServletRequest request = currentHttpRequest();
            if (request != null
                    && TELEGRAM_CHANNEL.equalsIgnoreCase(request.getHeader(AUTH_CHANNEL_HEADER))) {
                String delegatedSub = request.getHeader(DELEGATED_USER_SUB_HEADER);
                String delegatedEmail = request.getHeader(DELEGATED_USER_EMAIL_HEADER);

                if (StringUtils.hasText(delegatedSub) && StringUtils.hasText(delegatedEmail)) {
                    return delegatedEmail.trim();
                }
                throw new IllegalStateException("Delegated Telegram customer identity headers are missing");
            }
        }

        // 2. Cas normal : JWT direct du client
        String email = jwt.getClaimAsString("email");
        if (!StringUtils.hasText(email)) {
            throw new IllegalStateException("Customer email not found in JWT");
        }

        return email.trim();
    }

    private boolean isTrustedChatbotService(Jwt jwt) {
        String azp = jwt.getClaimAsString("azp");
        String clientId = jwt.getClaimAsString("client_id");
        String preferredUsername = jwt.getClaimAsString("preferred_username");

        return trustedChatbotClientId.equals(azp)
                || trustedChatbotClientId.equals(clientId)
                || ("service-account-" + trustedChatbotClientId).equals(preferredUsername);
    }

    private HttpServletRequest currentHttpRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return attrs.getRequest();
        }
        return null;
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
