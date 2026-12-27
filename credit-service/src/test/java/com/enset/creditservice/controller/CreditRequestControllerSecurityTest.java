package com.enset.creditservice.controller;

import com.enset.creditservice.config.JwtAuthConverter;
import com.enset.creditservice.config.SecurityConfig;
import com.enset.creditservice.dto.CreditDashboardDTO;
import com.enset.creditservice.entity.CreditRequest;
import com.enset.creditservice.entity.enumiration.CreditRequestChannel;
import com.enset.creditservice.entity.enumiration.CreditRequestStatus;
import com.enset.creditservice.exception.GlobalExceptionHandler;
import com.enset.creditservice.service.CreditRequestService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CreditRequestController.class)
@Import({SecurityConfig.class, JwtAuthConverter.class, GlobalExceptionHandler.class})
class CreditRequestControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CreditRequestService creditRequestService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void dashboard_rejectsUnauthenticatedWith401() throws Exception {
        mockMvc.perform(get("/api/credit-service/dashboard"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void dashboard_rejectsClientRoleWith403() throws Exception {
        mockMvc.perform(get("/api/credit-service/dashboard")
                        .with(jwt()
                                .jwt(j -> j
                                        .claim("email", "client1@ebank.ma")
                                        .claim("realm_access", Map.of("roles", List.of("CLIENT"))))
                                .authorities(new SimpleGrantedAuthority("ROLE_CLIENT"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void decisionEndpoint_rejectsClientRoleWith403() throws Exception {
        mockMvc.perform(patch("/api/credit-service/CR-12345678/decision")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACCEPTED\",\"reason\":\"self approve\"}")
                        .with(jwt()
                                .jwt(j -> j
                                        .claim("email", "client1@ebank.ma")
                                        .claim("realm_access", Map.of("roles", List.of("CLIENT"))))
                                .authorities(new SimpleGrantedAuthority("ROLE_CLIENT"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void getByReference_allowsOwnerAndRejectsAnotherClientWith403() throws Exception {
        CreditRequest ownedByClient1 = CreditRequest.builder()
                .id(1L)
                .reference("CR-OWN00001")
                .customerEmail("client1@ebank.ma")
                .amount(new BigDecimal("18000.00"))
                .duration(18)
                .status(CreditRequestStatus.PENDING)
                .channel(CreditRequestChannel.TELEGRAM)
                .build();

        when(creditRequestService.getByReference("CR-OWN00001")).thenReturn(ownedByClient1);

        mockMvc.perform(get("/api/credit-service/CR-OWN00001")
                        .with(jwt()
                                .jwt(j -> j
                                        .claim("email", "client1@ebank.ma")
                                        .claim("realm_access", Map.of("roles", List.of("CLIENT"))))
                                .authorities(new SimpleGrantedAuthority("ROLE_CLIENT"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reference").value("CR-OWN00001"));

        mockMvc.perform(get("/api/credit-service/CR-OWN00001")
                        .with(jwt()
                                .jwt(j -> j
                                        .claim("email", "client2@ebank.ma")
                                        .claim("realm_access", Map.of("roles", List.of("CLIENT"))))
                                .authorities(new SimpleGrantedAuthority("ROLE_CLIENT"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void dashboard_allowsAdminAndParsesDateBounds() throws Exception {
        LocalDateTime expectedFrom = LocalDateTime.of(2026, 12, 1, 0, 0);
        LocalDateTime expectedTo = LocalDateTime.of(2026, 12, 27, LocalTime.MAX.getHour(),
                LocalTime.MAX.getMinute(), LocalTime.MAX.getSecond(), LocalTime.MAX.getNano());

        CreditDashboardDTO dto = new CreditDashboardDTO(
                4, 1, 2, 1, 3,
                1800.0, 30.0,
                new BigDecimal("95000.00"),
                2, 2,
                expectedFrom, expectedTo
        );

        when(creditRequestService.getDashboard(expectedFrom, expectedTo)).thenReturn(dto);

        mockMvc.perform(get("/api/credit-service/dashboard")
                        .param("from", "2026-12-01")
                        .param("to", "2026-12-27")
                        .with(jwt()
                                .jwt(j -> j
                                        .claim("email", "admin@ebank.ma")
                                        .claim("realm_access", Map.of("roles", List.of("ADMIN"))))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingCount").value(1))
                .andExpect(jsonPath("$.acceptedCount").value(2))
                .andExpect(jsonPath("$.rejectedCount").value(1))
                .andExpect(jsonPath("$.averageProcessingDelaySeconds").value(1800.0))
                .andExpect(jsonPath("$.angularCount").value(2))
                .andExpect(jsonPath("$.telegramCount").value(2));

        verify(creditRequestService).getDashboard(expectedFrom, expectedTo);
    }

    @Test
    void dashboard_returns400ForMalformedDateOrInvalidRange() throws Exception {
        mockMvc.perform(get("/api/credit-service/dashboard")
                        .param("from", "not-a-date")
                        .with(jwt()
                                .jwt(j -> j
                                        .claim("email", "admin@ebank.ma")
                                        .claim("realm_access", Map.of("roles", List.of("ADMIN"))))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        when(creditRequestService.getDashboard(any(), any()))
                .thenThrow(new IllegalArgumentException("Start date ('from') must be before or equal to end date ('to')"));

        mockMvc.perform(get("/api/credit-service/dashboard")
                        .param("from", "2026-12-27")
                        .param("to", "2026-12-01")
                        .with(jwt()
                                .jwt(j -> j
                                        .claim("email", "admin@ebank.ma")
                                        .claim("realm_access", Map.of("roles", List.of("ADMIN"))))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Start date ('from') must be before or equal to end date ('to')"));
    }

    @Test
    void makeDecision_returns409WhenAlreadyProcessed() throws Exception {
        when(creditRequestService.makeDecision(eq("CR-DONE0001"), eq(CreditRequestStatus.REJECTED), eq("Retry")))
                .thenThrow(new IllegalStateException("This credit request has already been processed"));

        mockMvc.perform(patch("/api/credit-service/CR-DONE0001/decision")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"REJECTED\",\"reason\":\"Retry\"}")
                        .with(jwt()
                                .jwt(j -> j
                                        .claim("email", "admin@ebank.ma")
                                        .claim("realm_access", Map.of("roles", List.of("ADMIN"))))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }
}
