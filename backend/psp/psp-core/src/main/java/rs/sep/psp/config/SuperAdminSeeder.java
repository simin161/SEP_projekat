package rs.sep.psp.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import rs.sep.psp.model.PspUser;
import rs.sep.psp.model.enums.ActorType;
import rs.sep.psp.model.enums.AuditAction;
import rs.sep.psp.model.enums.AuditResult;
import rs.sep.psp.model.enums.Role;
import rs.sep.psp.repository.PspUserRepository;
import rs.sep.psp.service.AuditService;

import java.util.Locale;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class SuperAdminSeeder implements CommandLineRunner {

    private final PspUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final SecurityProperties properties;

    @Override
    public void run(String... args) {
        if (userRepository.existsByRole(Role.SUPER_ADMIN)) {
            return;
        }
        SecurityProperties.SuperAdmin config = properties.superAdmin();
        if (config == null || isBlank(config.email()) || isBlank(config.password())) {
            log.warn("No super admin exists and sep.security.super-admin is not configured; skipping seed");
            return;
        }
        try {
            PspUser admin = userRepository.save(PspUser.builder()
                    .email(config.email().trim().toLowerCase(Locale.ROOT))
                    .passwordHash(passwordEncoder.encode(config.password()))
                    .role(Role.SUPER_ADMIN)
                    .mustChangePassword(true)
                    .build());
            auditService.log(null, ActorType.SERVICE, AuditAction.SUPER_ADMIN_SEEDED, "psp_user",
                    admin.getId().toString(), AuditResult.SUCCESS, null, Map.of("role", Role.SUPER_ADMIN.name()));
            log.info("Super admin created; the password must be changed at first login");
        } catch (DataIntegrityViolationException e) {
            log.info("Super admin was created concurrently by another instance");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
