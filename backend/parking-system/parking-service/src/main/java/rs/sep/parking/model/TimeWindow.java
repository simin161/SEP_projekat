package rs.sep.parking.model;

import java.time.LocalTime;

public record TimeWindow(LocalTime from, LocalTime to) {
    public boolean covers(LocalTime time) {
        if (from.equals(to)) {
            return true;                                              // 00:00–00:00 = whole day
        }
        if (from.isBefore(to)) {
            return !time.isBefore(from) && time.isBefore(to);         // 07:00–21:00
        }
        return !time.isBefore(from) || time.isBefore(to);             // 22:00–07:00, crosses midnight
    }
}
