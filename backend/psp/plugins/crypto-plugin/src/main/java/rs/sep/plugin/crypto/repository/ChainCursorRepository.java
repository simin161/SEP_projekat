package rs.sep.plugin.crypto.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import rs.sep.plugin.crypto.model.ChainCursor;

import java.time.Instant;

public interface ChainCursorRepository extends JpaRepository<ChainCursor, String> {

    @Modifying
    @Query(value = """
            INSERT INTO chain_cursor (network, last_block, last_block_time)
            VALUES (:network, :block, :blockTime)
            ON CONFLICT (network) DO UPDATE
            SET last_block = EXCLUDED.last_block, last_block_time = EXCLUDED.last_block_time
            WHERE chain_cursor.last_block < EXCLUDED.last_block
            """, nativeQuery = true)
    int advance(@Param("network") String network, @Param("block") long block, @Param("blockTime") Instant blockTime);
}
