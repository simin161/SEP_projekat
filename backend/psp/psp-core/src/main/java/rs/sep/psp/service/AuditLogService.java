package rs.sep.psp.service;

import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.psp.dto.request.AuditLogFilter;
import rs.sep.psp.dto.response.AuditLogResponse;
import rs.sep.psp.dto.response.PageResponse;
import rs.sep.psp.exception.ValidationException;
import rs.sep.psp.model.AuditLog;
import rs.sep.psp.model.PspUser;
import rs.sep.psp.model.enums.ActorType;
import rs.sep.psp.model.enums.AuditAction;
import rs.sep.psp.model.enums.AuditResult;
import rs.sep.psp.repository.AuditLogRepository;
import rs.sep.psp.repository.PspUserRepository;
import rs.sep.psp.security.CurrentUser;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AuditLogService {

    static final int MAX_PAGE_SIZE = 100;
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final AuditLogRepository auditLogRepository;
    private final PspUserRepository userRepository;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public PageResponse<AuditLogResponse> search(AuditLogFilter filter, int page, int size, CurrentUser viewer,
                                                 String sourceIp) {
        if (filter.from() != null && filter.to() != null && filter.from().isAfter(filter.to())) {
            throw new ValidationException("auditLog.invalidRange", "'from' must not be after 'to'");
        }
        PageRequest pageRequest = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE), NEWEST_FIRST);
        Page<AuditLog> result = auditLogRepository.findAll(matching(filter), pageRequest);

        Set<UUID> actorIds = result.getContent().stream()
                .map(AuditLog::getActorUserId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, String> emails = userRepository.findAllById(actorIds).stream()
                .collect(Collectors.toMap(PspUser::getId, PspUser::getEmail));

        auditService.log(viewer.userId(), ActorType.USER, AuditAction.AUDIT_LOG_VIEWED, "audit_log", null,
                AuditResult.SUCCESS, sourceIp, describe(filter, pageRequest));
        return PageResponse.of(result, entry -> AuditLogResponse.of(entry, emails.get(entry.getActorUserId())));
    }

    private static Specification<AuditLog> matching(AuditLogFilter filter) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (filter.actor() != null) {
                predicates.add(cb.equal(root.get("actorUserId"), filter.actor()));
            }
            if (filter.action() != null && !filter.action().isBlank()) {
                predicates.add(cb.equal(root.get("action"), filter.action().trim().toUpperCase(Locale.ROOT)));
            }
            if (filter.result() != null) {
                predicates.add(cb.equal(root.get("result"), filter.result()));
            }
            if (filter.from() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), filter.from()));
            }
            if (filter.to() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), filter.to()));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static Map<String, Object> describe(AuditLogFilter filter, PageRequest pageRequest) {
        Map<String, Object> details = new HashMap<>();
        if (filter.actor() != null) {
            details.put("actor", filter.actor().toString());
        }
        if (filter.action() != null && !filter.action().isBlank()) {
            details.put("action", filter.action().trim().toUpperCase(Locale.ROOT));
        }
        if (filter.result() != null) {
            details.put("result", filter.result().name());
        }
        if (filter.from() != null) {
            details.put("from", filter.from().toString());
        }
        if (filter.to() != null) {
            details.put("to", filter.to().toString());
        }
        details.put("page", pageRequest.getPageNumber());
        details.put("size", pageRequest.getPageSize());
        return details;
    }
}
