package rs.sep.psp.repository;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import rs.sep.psp.model.PaymentMethod;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentMethodRepository extends JpaRepository<PaymentMethod, UUID> {

    @EntityGraph(attributePaths = "plugin")
    List<PaymentMethod> findAllByOrderByCodeAsc();

    Optional<PaymentMethod> findByCode(String code);

    List<PaymentMethod> findAllByPlugin_Id(UUID pluginId);
}
