package rs.sep.psp.controller;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import rs.sep.psp.dto.request.AuditLogFilter;
import rs.sep.psp.dto.response.AuditLogResponse;
import rs.sep.psp.dto.response.PageResponse;
import rs.sep.psp.model.enums.AuditResult;
import rs.sep.psp.security.CurrentUser;
import rs.sep.psp.service.AuditLogService;
import rs.sep.psp.util.ClientIpResolver;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/audit-logs")
@RequiredArgsConstructor
public class AdminAuditController {

    private final AuditLogService auditLogService;
    private final ClientIpResolver clientIpResolver;

    @GetMapping
    PageResponse<AuditLogResponse> search(@AuthenticationPrincipal CurrentUser currentUser,
                                          @RequestParam(required = false) UUID actor,
                                          @RequestParam(required = false) String action,
                                          @RequestParam(required = false) AuditResult result,
                                          @RequestParam(required = false) Instant from,
                                          @RequestParam(required = false) Instant to,
                                          @RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "20") int size,
                                          HttpServletRequest httpRequest) {
        return auditLogService.search(new AuditLogFilter(actor, action, result, from, to), page, size, currentUser,
                clientIpResolver.resolve(httpRequest));
    }
}
