package rs.sep.parking.repositories;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import rs.sep.parking.model.Zone;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ZoneRepository extends JpaRepository<Zone, UUID>, JpaSpecificationExecutor<Zone> {

    @Override
    @EntityGraph(attributePaths = {"rule", "tariffs"})
    List<Zone> findAll(Specification<Zone> spec, Sort sort);

    @EntityGraph(attributePaths = {"rule", "tariffs"})
    Optional<Zone> findWithDetailsById(UUID id);
}
