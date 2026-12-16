package edu.korkyt.booking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDateTime;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TimeSlotTest {
    @ParameterizedTest(name = "{0}–{1} overlaps 10:00–11:00: {2}")
    @CsvSource({
            "09:00, 10:00, false",
            "09:30, 10:30, true",
            "10:00, 11:00, true",
            "10:15, 10:45, true",
            "09:00, 12:00, true",
            "10:30, 11:30, true",
            "11:00, 12:00, false"
    })
    void comparesTimeSlots(String start, String end, boolean expected) {
        TimeSlot booking = slot("10:00", "11:00");
        TimeSlot other = slot(start, end);
        assertEquals(expected, booking.overlaps(other));
        assertEquals(expected, other.overlaps(booking));
    }

    @ParameterizedTest
    @CsvSource({"10:00, 10:00", "11:00, 10:00"})
    void rejectsTimeSlotsWithoutPositiveDuration(String start, String end) {
        assertThrows(IllegalArgumentException.class, () -> slot(start, end));
    }

    private TimeSlot slot(String start, String end) {
        return new TimeSlot(LocalDateTime.parse("2030-04-08T" + start),
                LocalDateTime.parse("2030-04-08T" + end));
    }
}
