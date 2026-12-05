package rs.sep.parking.repositories;

import org.springframework.data.jpa.repository.JpaRepository;
import rs.sep.parking.model.ScheduledNotification;

import java.util.UUID;

public interface ScheduledNotificationRepository extends JpaRepository<ScheduledNotification, UUID> {
}
