package edu.korkyt.booking;

import java.time.LocalDateTime;

record TimeSlot(LocalDateTime start, LocalDateTime end) {
    TimeSlot {
        if (start == null || end == null || !start.isBefore(end)) {
            throw new IllegalArgumentException("Start time must be before end time.");
        }
    }

    boolean overlaps(TimeSlot other) {
        return start.isBefore(other.end) && other.start.isBefore(end);
    }
}
