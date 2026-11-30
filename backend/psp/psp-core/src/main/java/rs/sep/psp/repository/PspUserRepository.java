package rs.sep.psp.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import rs.sep.psp.model.PspUser;

import java.util.Optional;
import java.util.UUID;

public interface PspUserRepository extends JpaRepository<PspUser, UUID> {

    Optional<PspUser> findByEmail(String email);
}
