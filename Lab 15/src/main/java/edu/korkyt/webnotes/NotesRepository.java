package edu.korkyt.webnotes;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
class NotesRepository {
    private final EntityManager entities;

    NotesRepository(EntityManager entities) {
        this.entities = entities;
    }

    @Transactional(readOnly = true)
    List<Note> search(String owner, String term) {
        return entities.createQuery("""
                select new edu.korkyt.webnotes.Note(note.id, note.title, note.body)
                from NoteEntity note
                where note.owner = :owner
                  and (locate(lower(:term), lower(note.title)) > 0
                    or locate(lower(:term), lower(note.body)) > 0)
                order by note.title, note.id
                """, Note.class)
                .setParameter("owner", owner)
                .setParameter("term", term)
                .getResultList();
    }

    @Transactional
    Note create(String owner, String title, String body) {
        UUID id = UUID.randomUUID();
        entities.persist(new NoteEntity(id, owner, title, body));
        return new Note(id, title, body);
    }

    @Transactional
    boolean delete(String owner, UUID id) {
        return entities.createQuery("delete from NoteEntity note where note.id = :id and note.owner = :owner")
                .setParameter("id", id)
                .setParameter("owner", owner)
                .executeUpdate() == 1;
    }
}
