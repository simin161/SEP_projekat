package rs.sep.psp.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import rs.sep.psp.model.AuditLog;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {
}
