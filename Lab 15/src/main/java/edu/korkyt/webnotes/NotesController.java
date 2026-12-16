package edu.korkyt.webnotes;

import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class NotesController {
    record NoteRequest(String title, String body) {}

    private final NotesRepository notes;

    NotesController(NotesRepository notes) {
        this.notes = notes;
    }

    @GetMapping("/csrf")
    CsrfToken csrf(CsrfToken token) {
        return token;
    }

    @GetMapping("/api/notes")
    List<Note> search(Principal user, @RequestParam(defaultValue = "") String q) {
        if (q.length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return notes.search(user.getName(), q.strip());
    }

    @PostMapping(path = "/api/notes", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    Note create(Principal user, @RequestBody NoteRequest note) {
        if (isInvalidText(note.title(), 100) || isInvalidText(note.body(), 8000)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return notes.create(user.getName(), note.title().strip(), note.body());
    }

    @DeleteMapping("/api/notes/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(Principal user, @PathVariable UUID id) {
        if (!notes.delete(user.getName(), id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    private static boolean isInvalidText(String value, int maxLength) {
        return value == null || value.isBlank() || value.length() > maxLength;
    }
}
