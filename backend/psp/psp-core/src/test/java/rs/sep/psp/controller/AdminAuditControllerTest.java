package rs.sep.psp.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import rs.sep.psp.config.SecurityConfig;
import rs.sep.psp.dto.request.AuditLogFilter;
import rs.sep.psp.dto.response.AuditLogResponse;
import rs.sep.psp.dto.response.PageResponse;
import rs.sep.psp.model.enums.ActorType;
import rs.sep.psp.model.enums.AuditResult;
import rs.sep.psp.model.enums.Role;
import rs.sep.psp.security.CurrentUser;
import rs.sep.psp.security.SessionScope;
import rs.sep.psp.security.SessionService;
import rs.sep.psp.service.AuditLogService;
import rs.sep.psp.util.ClientIpResolver;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminAuditController.class)
@Import({SecurityConfig.class, ClientIpResolver.class})
class AdminAuditControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    AuditLogService auditLogService;

    @MockitoBean
    SessionService sessionService;

    @Test
    void superAdminSearchesWithFilters() throws Exception {
        givenSession("admin", Role.SUPER_ADMIN);
        UUID actor = UUID.randomUUID();
        AuditLogResponse row = new AuditLogResponse(7, Instant.parse("2026-12-05T10:00:00Z"), actor,
                "admin@psp.local", ActorType.USER, "LOGIN_FAILED", "psp_user", actor.toString(), AuditResult.FAILURE,
                "10.0.0.1", Map.of("reason", "BAD_PASSWORD"));
        given(auditLogService.search(any(), eq(1), eq(50), any(), any()))
                .willReturn(new PageResponse<>(List.of(row), 1, 50, 51, 2));

        mvc.perform(get("/api/admin/audit-logs").header("Authorization", "Bearer admin")
                        .param("actor", actor.toString()).param("action", "LOGIN_FAILED").param("result", "FAILURE")
                        .param("from", "2026-12-01T00:00:00Z").param("page", "1").param("size", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].actorEmail").value("admin@psp.local"))
                .andExpect(jsonPath("$.content[0].details.reason").value("BAD_PASSWORD"))
                .andExpect(jsonPath("$.totalElements").value(51))
                .andExpect(jsonPath("$.totalPages").value(2));
        verify(auditLogService).search(eq(new AuditLogFilter(actor, "LOGIN_FAILED", AuditResult.FAILURE,
                Instant.parse("2026-12-01T00:00:00Z"), null)), eq(1), eq(50), any(), any());
    }

    @Test
    void merchantAdminCannotReadTheAuditLog() throws Exception {
        givenSession("merchant", Role.MERCHANT_ADMIN);

        mvc.perform(get("/api/admin/audit-logs").header("Authorization", "Bearer merchant"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(auditLogService);
    }

    @Test
    void malformedDateIsA400() throws Exception {
        givenSession("admin", Role.SUPER_ADMIN);

        mvc.perform(get("/api/admin/audit-logs").header("Authorization", "Bearer admin").param("from", "yesterday"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(auditLogService);
    }

    private void givenSession(String token, Role role) {
        UUID merchantId = role == Role.MERCHANT_ADMIN ? UUID.randomUUID() : null;
        given(sessionService.find(token)).willReturn(Optional.of(
                new CurrentUser(UUID.randomUUID(), role, merchantId, SessionScope.FULL, "psp:session:" + token)));
    }
}
