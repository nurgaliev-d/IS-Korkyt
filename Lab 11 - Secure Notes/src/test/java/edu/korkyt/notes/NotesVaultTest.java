package edu.korkyt.notes;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NotesVaultTest {
    private static final String TITLE = "Зертханалық жазба";
    private static final String BODY = "Only a sample note\nЕкінші жол";

    @TempDir
    Path directory;

    @Test
    void savesUnicodeAndLoadsItAfterClosing() throws Exception {
        try (var vault = open(true)) {
            vault.add(TITLE, BODY);
        }
        try (var vault = open(false)) {
            assertEquals(List.of(new NotesVault.Note(TITLE, BODY)), vault.notes());
        }
    }

    @Test
    void storesNeitherNoteTitleNorBodyAsPlaintext() throws Exception {
        try (var vault = open(true)) {
            vault.add("Example title", "Example confidential text");
        }
        String fileContents = new String(Files.readAllBytes(path()), StandardCharsets.ISO_8859_1);
        assertTrue(fileContents.startsWith("SNOT"));
        assertFalse(fileContents.contains("Example title"));
        assertFalse(fileContents.contains("Example confidential text"));
    }

    @Test
    void rejectsWrongPassphraseWithoutChangingTheFile() throws Exception {
        createSampleVault();
        byte[] previous = Files.readAllBytes(path());
        assertThrows(GeneralSecurityException.class,
                () -> NotesVault.unlock(path(), "a different sample passphrase".toCharArray(), false));
        assertArrayEquals(previous, Files.readAllBytes(path()));
        try (var vault = open(false)) {
            assertEquals(1, vault.notes().size());
        }
    }

    @Test
    void rejectsCiphertextModifiedOnDisk() throws Exception {
        createSampleVault();
        byte[] changed = Files.readAllBytes(path());
        changed[changed.length - 17] ^= 1; // The last ciphertext byte precedes the 16-byte GCM tag.
        Files.write(path(), changed);
        assertThrows(GeneralSecurityException.class, () -> open(false));
        assertArrayEquals(changed, Files.readAllBytes(path()));
    }

    @Test
    void savesDeletionAndUsesFreshCiphertextForTheSameEmptyVault() throws Exception {
        byte[] firstFile;
        try (var vault = open(true)) {
            firstFile = Files.readAllBytes(path());
            vault.add(TITLE, BODY);
            vault.delete(0);
        }
        assertFalse(Arrays.equals(firstFile, Files.readAllBytes(path())));
        try (var vault = open(false)) {
            assertTrue(vault.notes().isEmpty());
        }
    }

    @Test
    void rejectsInvalidInputBeforeSaving() throws Exception {
        Path file = path();
        char[] shortPassphrase = "short".toCharArray();
        assertThrows(IllegalArgumentException.class, () -> NotesVault.unlock(file, shortPassphrase, true));
        assertFalse(Files.exists(path()));
        try (var vault = open(true)) {
            byte[] prior = Files.readAllBytes(path());
            assertThrows(IllegalArgumentException.class, () -> vault.add(" ", BODY));
            String oversizedBody = "a".repeat(8_001);
            assertThrows(IllegalArgumentException.class, () -> vault.add(TITLE, oversizedBody));
            assertTrue(vault.notes().isEmpty());
            assertArrayEquals(prior, Files.readAllBytes(path()));
        }
    }

    @Test
    void preventsConcurrentWindowsAndReleasesLockOnClose() throws Exception {
        try (var first = open(true)) {
            assertThrows(IOException.class, () -> open(false));
            first.add(TITLE, BODY);
        }
        try (var reopened = open(false)) {
            assertEquals(1, reopened.notes().size());
        }
    }

    @Test
    void refusesToOverwriteAnExistingVault() throws Exception {
        createSampleVault();
        byte[] file = Files.readAllBytes(path());
        assertThrows(IOException.class, () -> open(true));
        assertArrayEquals(file, Files.readAllBytes(path()));
    }

    private void createSampleVault() throws Exception {
        try (var vault = open(true)) {
            vault.add(TITLE, BODY);
        }
    }

    private NotesVault open(boolean create) throws IOException, GeneralSecurityException {
        return NotesVault.unlock(path(), "sample passphrase for tests only".toCharArray(), create);
    }

    private Path path() {
        return directory.resolve("vault.dat");
    }
}
