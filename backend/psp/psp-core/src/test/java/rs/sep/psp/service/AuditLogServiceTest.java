package rs.sep.psp.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import rs.sep.psp.dto.request.AuditLogFilter;
import rs.sep.psp.dto.response.AuditLogResponse;
import rs.sep.psp.dto.response.PageResponse;
import rs.sep.psp.exception.ValidationException;
import rs.sep.psp.model.AuditLog;
import rs.sep.psp.model.BaseEntity;
import rs.sep.psp.model.PspUser;
import rs.sep.psp.model.enums.ActorType;
import rs.sep.psp.model.enums.AuditAction;
import rs.sep.psp.model.enums.AuditResult;
import rs.sep.psp.model.enums.Role;
import rs.sep.psp.repository.AuditLogRepository;
import rs.sep.psp.repository.PspUserRepository;
import rs.sep.psp.security.CurrentUser;
import rs.sep.psp.security.SessionScope;

import java.lang.reflect.Field;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class AuditLogServiceTest {

    private static final String IP = "10.0.0.1";
    private static final AuditLogFilter NO_FILTER = new AuditLogFilter(null, null, null, null, null);

    private final AuditLogRepository auditLogRepository = mock(AuditLogRepository.class);
    private final PspUserRepository userRepository = mock(PspUserRepository.class);
    private final AuditService auditService = mock(AuditService.class);
    private final AuditLogService service = new AuditLogService(auditLogRepository, userRepository, auditService);
    private final CurrentUser viewer = new CurrentUser(UUID.randomUUID(), Role.SUPER_ADMIN, null, SessionScope.FULL,
            "psp:session:x");

    private PspUser admin;

    @BeforeEach
    void setUp() throws Exception {
        admin = PspUser.builder().email("admin@psp.local").build();
        Field id = BaseEntity.class.getDeclaredField("id");
        id.setAccessible(true);
        id.set(admin, UUID.randomUUID());
    }

    @Test
    void returnsEntriesWithTheActorsEmail() {
        AuditLog byAdmin = entry(admin.getId(), "LOGIN_SUCCEEDED");
        AuditLog bySystem = entry(null, "SUPER_ADMIN_SEEDED");
        givenPage(List.of(byAdmin, bySystem));
        given(userRepository.findAllById(any())).willReturn(List.of(admin));

        PageResponse<AuditLogResponse> page = service.search(NO_FILTER, 0, 20, viewer, IP);

        assertThat(page.content()).extracting(AuditLogResponse::actorEmail).containsExactly("admin@psp.local", null);
        assertThat(page.content()).extracting(AuditLogResponse::action)
                .containsExactly("LOGIN_SUCCEEDED", "SUPER_ADMIN_SEEDED");
        assertThat(page.totalElements()).isEqualTo(2);
    }

    @Test
    void sortsNewestFirstAndCapsThePageSize() {
        ArgumentCaptor<Pageable> pageable = givenPage(List.of());

        service.search(NO_FILTER, -3, 10_000, viewer, IP);

        assertThat(pageable.getValue().getPageNumber()).isZero();
        assertThat(pageable.getValue().getPageSize()).isEqualTo(AuditLogService.MAX_PAGE_SIZE);
        assertThat(pageable.getValue().getSort()).isEqualTo(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
    }

    @Test
    void viewingTheLogIsItselfAudited() {
        givenPage(List.of());
        AuditLogFilter filter = new AuditLogFilter(admin.getId(), "login_failed", AuditResult.FAILURE, null, null);

        service.search(filter, 0, 20, viewer, IP);

        verify(auditService).log(eq(viewer.userId()), eq(ActorType.USER), eq(AuditAction.AUDIT_LOG_VIEWED),
                eq("audit_log"), any(), eq(AuditResult.SUCCESS), eq(IP),
                eq(Map.of("actor", admin.getId().toString(), "action", "LOGIN_FAILED", "result", "FAILURE",
                        "page", 0, "size", 20)));
    }

    @Test
    void rejectsARangeThatEndsBeforeItStarts() {
        AuditLogFilter filter = new AuditLogFilter(null, null, null, Instant.parse("2026-12-05T10:00:00Z"),
                Instant.parse("2026-12-01T10:00:00Z"));

        assertThatThrownBy(() -> service.search(filter, 0, 20, viewer, IP))
                .isInstanceOf(ValidationException.class)
                .hasFieldOrPropertyWithValue("code", "auditLog.invalidRange");
        verifyNoInteractions(auditLogRepository, auditService);
    }

    @SuppressWarnings("unchecked")
    private ArgumentCaptor<Pageable> givenPage(List<AuditLog> entries) {
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        Page<AuditLog> page = new PageImpl<>(entries);
        given(auditLogRepository.findAll(any(Specification.class), pageable.capture())).willReturn(page);
        return pageable;
    }

    private static AuditLog entry(UUID actor, String action) {
        return AuditLog.builder().id(1L).actorUserId(actor).actorType(actor == null ? ActorType.SERVICE : ActorType.USER)
                .action(action).result(AuditResult.SUCCESS).createdAt(Instant.parse("2026-12-05T10:00:00Z")).build();
    }
}
