package rs.sep.psp.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import rs.sep.psp.model.Plugin;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PluginRepository extends JpaRepository<Plugin, UUID> {

    boolean existsByCode(String code);

    List<Plugin> findAllByOrderByCodeAsc();
    Optional<Plugin> findByCode(String code);
}
