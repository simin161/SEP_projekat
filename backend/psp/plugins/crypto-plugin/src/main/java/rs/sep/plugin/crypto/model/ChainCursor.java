package rs.sep.plugin.crypto.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Getter
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "chain_cursor")
public class ChainCursor {

    @Id
    @Column(length = 32)
    private String network;

    @Column(nullable = false)
    private long lastBlock;

    @Column(nullable = false)
    private Instant lastBlockTime;
}
