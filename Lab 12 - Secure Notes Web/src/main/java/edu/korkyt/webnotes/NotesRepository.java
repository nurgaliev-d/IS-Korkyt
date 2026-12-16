package edu.korkyt.webnotes;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class NotesRepository {
    record Note(UUID id, String title, String body) {}

    private final JdbcTemplate jdbc;

    NotesRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    List<Note> search(String owner, String term) {
        return jdbc.query("""
                SELECT id, title, body FROM notes
                WHERE owner = ? AND (LOCATE(LOWER(?), LOWER(title)) > 0 OR LOCATE(LOWER(?), LOWER(body)) > 0)
                ORDER BY title, id
                """,
                (row, index) -> new Note(row.getObject("id", UUID.class), row.getString("title"), row.getString("body")),
                owner, term, term);
    }

    Note create(String owner, String title, String body) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO notes (id, owner, title, body) VALUES (?, ?, ?, ?)", id, owner, title, body);
        return new Note(id, title, body);
    }

    boolean delete(String owner, UUID id) {
        return jdbc.update("DELETE FROM notes WHERE id = ? AND owner = ?", id, owner) == 1;
    }
}
