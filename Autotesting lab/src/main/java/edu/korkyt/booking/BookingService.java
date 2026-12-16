package edu.korkyt.booking;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
class BookingService {
    record Equipment(String id, String name, String description) {}
    record Booking(UUID id, String equipmentId, String studentName, TimeSlot slot) {}

    private final List<Equipment> equipment = List.of(
            new Equipment("oscilloscope", "Oscilloscope", "Measure and inspect electrical signals."),
            new Equipment("multimeter", "Digital multimeter", "Measure voltage, current, and resistance."),
            new Equipment("soldering-station", "Soldering station", "Assemble and repair circuit boards."));
    private final List<Booking> bookings = new ArrayList<>();

    List<Equipment> equipment() {
        return equipment;
    }

    synchronized List<Booking> bookings() {
        return bookings.stream()
                .sorted(Comparator.comparing(booking -> booking.slot().start()))
                .toList();
    }

    synchronized Booking book(String equipmentId, String studentName, LocalDateTime start, LocalDateTime end) {
        if (equipment.stream().noneMatch(item -> item.id().equals(equipmentId))) {
            throw new NoSuchElementException("Equipment not found.");
        }
        if (studentName == null || studentName.isBlank() || studentName.strip().length() > 80) {
            throw new IllegalArgumentException("Enter a student name of 1 to 80 characters.");
        }
        TimeSlot slot = new TimeSlot(start, end);
        boolean conflict = bookings.stream().anyMatch(booking ->
                booking.equipmentId().equals(equipmentId) && booking.slot().overlaps(slot));
        if (conflict) {
            throw new BookingConflictException();
        }

        Booking booking = new Booking(UUID.randomUUID(), equipmentId, studentName.strip(), slot);
        bookings.add(booking);
        return booking;
    }

    synchronized void cancel(UUID id) {
        if (!bookings.removeIf(booking -> booking.id().equals(id))) {
            throw new NoSuchElementException("Booking not found.");
        }
    }

    static class BookingConflictException extends RuntimeException {
        BookingConflictException() {
            super("This equipment is already booked during that time.");
        }
    }
}
