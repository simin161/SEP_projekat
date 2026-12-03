package rs.sep.psp.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import rs.sep.psp.model.PspUser;
import rs.sep.psp.model.enums.Role;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface PspUserRepository extends JpaRepository<PspUser, UUID> {

    Optional<PspUser> findByEmail(String email);

    boolean existsByRole(Role role);

    @Modifying
    @Query("update PspUser u set u.failedLogins = u.failedLogins + 1 where u.id = :id")
    void incrementFailedLogins(@Param("id") UUID id);

    @Modifying
    @Query("update PspUser u set u.lockedUntil = :until, u.failedLogins = 0 where u.id = :id and u.failedLogins >= :max")
    int lockIfTooManyFailures(@Param("id") UUID id, @Param("max") int max, @Param("until") Instant until);

    @Modifying
    @Query("update PspUser u set u.failedLogins = 0, u.lockedUntil = null where u.id = :id")
    void resetFailedLogins(@Param("id") UUID id);

    @Modifying
    @Query("update PspUser u set u.lastTotpStep = :step where u.id = :id and (u.lastTotpStep is null or u.lastTotpStep < :step)")
    int claimTotpStep(@Param("id") UUID id, @Param("step") long step);
}
