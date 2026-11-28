package rs.sep.parking.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(name = "zone_rule")
public class ZoneRule {

    @Id
    @Column(name = "zone_id")
    private UUID zoneId;

    private int minParkingMinutes;

    private int maxParkingMinutes;

    private int parkingStepMinutes;

    private boolean extensionsAllowed;

    private Integer maxExtensionCount;

    private int maxMinutesPerExtension;
}
