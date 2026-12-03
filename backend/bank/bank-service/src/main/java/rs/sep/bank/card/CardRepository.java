package rs.sep.bank.card;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import rs.sep.bank.model.Card;

import java.util.Optional;
import java.util.UUID;

public interface CardRepository extends JpaRepository<Card, UUID> {

    /** Kartica se trazi po HMAC-u PAN-a, jer je sam PAN u bazi sifrovan. Ucitava i racun. */
    @EntityGraph(attributePaths = "account")
    Optional<Card> findByPanHash(byte[] panHash);

    boolean existsByPanHash(byte[] panHash);
}
