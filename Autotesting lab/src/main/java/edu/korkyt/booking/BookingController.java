package edu.korkyt.booking;

import java.time.LocalDateTime;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
@RequestMapping("/api")
class BookingController {
    record BookingRequest(String equipmentId, String studentName, LocalDateTime start, LocalDateTime end) {}
    record ApiError(String message) {}

    private final BookingService service;

    BookingController(BookingService service) {
        this.service = service;
    }

    @GetMapping("/equipment")
    List<BookingService.Equipment> equipment() {
        return service.equipment();
    }

    @GetMapping("/bookings")
    List<BookingService.Booking> bookings() {
        return service.bookings();
    }

    @PostMapping("/bookings")
    @ResponseStatus(HttpStatus.CREATED)
    BookingService.Booking book(@RequestBody BookingRequest request) {
        return service.book(request.equipmentId(), request.studentName(), request.start(), request.end());
    }

    @DeleteMapping("/bookings/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(@PathVariable UUID id) {
        service.cancel(id);
    }

    @ExceptionHandler(BookingService.BookingConflictException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    ApiError conflict(BookingService.BookingConflictException error) {
        return new ApiError(error.getMessage());
    }

    @ExceptionHandler(NoSuchElementException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    ApiError notFound(NoSuchElementException error) {
        return new ApiError(error.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ApiError invalidBooking(IllegalArgumentException error) {
        return new ApiError(error.getMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ApiError invalidBody() {
        return new ApiError("Send a JSON booking with start and end in YYYY-MM-DDTHH:mm format.");
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ApiError invalidId() {
        return new ApiError("Enter a valid booking ID.");
    }
}
