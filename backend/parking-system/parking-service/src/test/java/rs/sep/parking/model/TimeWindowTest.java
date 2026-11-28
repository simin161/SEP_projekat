package rs.sep.parking.model;

import org.junit.jupiter.api.Test;

import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

class TimeWindowTest {

    @Test
    void normalWindowIncludesStartAndExcludesEnd() {
        TimeWindow window = new TimeWindow(at(7, 0), at(21, 0));

        assertThat(window.covers(at(7, 0))).isTrue();
        assertThat(window.covers(at(12, 0))).isTrue();
        assertThat(window.covers(at(20, 59))).isTrue();
        assertThat(window.covers(at(21, 0))).isFalse();
        assertThat(window.covers(at(6, 59))).isFalse();
        assertThat(window.covers(at(3, 0))).isFalse();
    }

    @Test
    void windowCrossingMidnightCoversBothSides() {
        TimeWindow window = new TimeWindow(at(22, 0), at(7, 0));

        assertThat(window.covers(at(22, 0))).isTrue();
        assertThat(window.covers(at(23, 30))).isTrue();
        assertThat(window.covers(at(0, 0))).isTrue();
        assertThat(window.covers(at(6, 59))).isTrue();
        assertThat(window.covers(at(7, 0))).isFalse();
        assertThat(window.covers(at(12, 0))).isFalse();
        assertThat(window.covers(at(21, 59))).isFalse();
    }

    @Test
    void equalBoundsMeanWholeDay() {
        TimeWindow midnight = new TimeWindow(at(0, 0), at(0, 0));
        TimeWindow noon = new TimeWindow(at(12, 0), at(12, 0));

        assertThat(midnight.covers(at(0, 0))).isTrue();
        assertThat(midnight.covers(at(13, 37))).isTrue();
        assertThat(midnight.covers(at(23, 59))).isTrue();
        assertThat(noon.covers(at(11, 59))).isTrue();
        assertThat(noon.covers(at(12, 0))).isTrue();
    }

    private static LocalTime at(int hour, int minute) {
        return LocalTime.of(hour, minute);
    }
}
