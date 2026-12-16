package edu.korkyt.notes;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class NotesVault implements AutoCloseable {
    static final int MAX_TITLE = 100;
    static final int MAX_BODY = 8_000;
    private static final int MAX_NOTES = 64;
    private static final int MAX_FILE_BYTES = 2_000_000;
    private static final int MIN_PASSPHRASE = 12;
    private static final int MAX_PASSPHRASE = 128;

    record Note(String title, String body) {
        Note {
            if (title.isBlank() || title.length() > MAX_TITLE || body.isBlank() || body.length() > MAX_BODY) {
                throw new IllegalArgumentException("Enter a title (1–100 characters) and note text (1–8,000 characters).");
            }
        }
    }

    private final Path path;
    private final FileChannel lockChannel;
    private VaultCipher cipher;
    private List<Note> notes;

    private NotesVault(Path path, FileChannel lockChannel, VaultCipher cipher, List<Note> notes) {
        this.path = path;
        this.lockChannel = lockChannel;
        this.cipher = cipher;
        this.notes = List.copyOf(notes);
    }

    @SuppressWarnings("java:S2093") // A successful unlock hands the open lock channel to the returned vault.
    static NotesVault unlock(Path path, char[] passphrase, boolean create)
            throws IOException, GeneralSecurityException {
        if (passphrase.length == 0 || passphrase.length > MAX_PASSPHRASE ||
                (create && passphrase.length < MIN_PASSPHRASE)) {
            throw new IllegalArgumentException("Use a passphrase of 12–128 characters when creating a vault.");
        }
        Path absolutePath = path.toAbsolutePath().normalize();
        Files.createDirectories(absolutePath.getParent());
        Path lockPath = absolutePath.resolveSibling(absolutePath.getFileName() + ".lock");
        FileChannel channel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        boolean opened = false;
        try {
            acquireLock(channel);
            byte[] file = readFile(absolutePath, create);
            VaultCipher cipher = create ? VaultCipher.create(passphrase) : VaultCipher.open(passphrase, file);
            List<Note> notes = create ? List.of() : decode(cipher.decrypt(file));
            if (create) {
                writeVault(absolutePath, cipher, notes);
            }
            var vault = new NotesVault(absolutePath, channel, cipher, notes);
            opened = true;
            return vault;
        } finally {
            if (!opened) {
                channel.close();
            }
        }
    }

    private static void acquireLock(FileChannel channel) throws IOException {
        try {
            if (channel.tryLock() == null) {
                throw new IOException("The vault is open in another window.");
            }
        } catch (OverlappingFileLockException exception) {
            throw new IOException("The vault is open in another window.", exception);
        }
    }

    private static byte[] readFile(Path path, boolean create) throws IOException {
        if (create) {
            if (!Files.notExists(path)) {
                throw new IOException("A vault already exists at this location.");
            }
            return new byte[0];
        }
        try (var input = Files.newInputStream(path)) {
            byte[] file = input.readNBytes(MAX_FILE_BYTES + 1);
            if (file.length > MAX_FILE_BYTES) {
                throw new IOException("The vault file exceeds the supported size.");
            }
            return file;
        }
    }

    List<Note> notes() {
        requireUnlocked();
        return notes;
    }

    void add(String title, String body) throws IOException, GeneralSecurityException {
        requireUnlocked();
        if (notes.size() >= MAX_NOTES) {
            throw new IllegalArgumentException("This vault can store up to 64 notes.");
        }
        var next = new ArrayList<>(notes);
        next.add(new Note(title.strip(), body));
        save(next);
    }

    void delete(int index) throws IOException, GeneralSecurityException {
        requireUnlocked();
        var next = new ArrayList<>(notes);
        next.remove(index);
        save(next);
    }

    private void save(List<Note> next) throws IOException, GeneralSecurityException {
        writeVault(path, cipher, next);
        notes = List.copyOf(next);
    }

    private static void writeVault(Path path, VaultCipher cipher, List<Note> next)
            throws IOException, GeneralSecurityException {
        byte[] cleartext = encode(next);
        byte[] encrypted;
        try {
            encrypted = cipher.encrypt(cleartext);
        } finally {
            Arrays.fill(cleartext, (byte) 0);
        }
        Path temporary = Files.createTempFile(path.getParent(), "vault-", ".tmp");
        try {
            Files.write(temporary, encrypted);
            Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static byte[] encode(List<Note> notes) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var output = new DataOutputStream(bytes)) {
            output.writeInt(notes.size());
            for (Note note : notes) {
                output.writeUTF(note.title());
                output.writeUTF(note.body());
            }
        }
        return bytes.toByteArray();
    }

    private static List<Note> decode(byte[] cleartext) throws IOException {
        try (var input = new DataInputStream(new ByteArrayInputStream(cleartext))) {
            int count = input.readInt();
            if (count < 0 || count > MAX_NOTES) {
                throw new IOException("Invalid number of notes in the vault.");
            }
            var notes = new ArrayList<Note>(count);
            for (int index = 0; index < count; index++) {
                notes.add(new Note(input.readUTF(), input.readUTF()));
            }
            if (input.read() != -1) {
                throw new IOException("Unexpected data in the vault.");
            }
            return notes;
        } catch (IllegalArgumentException exception) {
            throw new IOException("Invalid note in the vault.", exception);
        } finally {
            Arrays.fill(cleartext, (byte) 0);
        }
    }

    private void requireUnlocked() {
        if (cipher == null) {
            throw new IllegalStateException("The vault is locked.");
        }
    }

    @Override
    public void close() throws IOException {
        cipher = null;
        notes = List.of();
        lockChannel.close();
    }
}
