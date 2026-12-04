package rs.sep.parking.repositories;

import org.springframework.data.jpa.repository.JpaRepository;
import rs.sep.parking.model.StatusChange;

public interface StatusChangeRepository extends JpaRepository<StatusChange, Long> {
}
