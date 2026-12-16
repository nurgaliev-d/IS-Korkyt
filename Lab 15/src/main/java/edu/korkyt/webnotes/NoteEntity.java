package edu.korkyt.webnotes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "notes")
class NoteEntity {
    @Id
    private UUID id;

    @Column(nullable = false, length = 64)
    private String owner;

    @Column(nullable = false, length = 100)
    private String title;

    @Column(nullable = false, length = 8000)
    private String body;

    protected NoteEntity() {}

    NoteEntity(UUID id, String owner, String title, String body) {
        this.id = id;
        this.owner = owner;
        this.title = title;
        this.body = body;
    }
}
