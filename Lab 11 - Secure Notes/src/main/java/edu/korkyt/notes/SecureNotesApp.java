package edu.korkyt.notes;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.WindowConstants;

public final class SecureNotesApp {
    private static final String LOCKED = "locked";
    private static final String UNLOCKED = "unlocked";

    private final Path path;
    private final JFrame window = new JFrame("Secure Notes");
    private final CardLayout layout = new CardLayout();
    private final JPanel cards = new JPanel(layout);
    private final JLabel prompt = new JLabel();
    private final JPasswordField passphrase = new JPasswordField(24);
    private final JLabel confirmationLabel = new JLabel("Repeat passphrase");
    private final JPasswordField confirmation = new JPasswordField(24);
    private final JButton unlock = new JButton();
    private final DefaultListModel<String> titles = new DefaultListModel<>();
    private final JList<String> notes = new JList<>(titles);
    private final JTextField title = new JTextField(28);
    private final JTextArea body = new JTextArea(12, 35);
    private final JButton add = new JButton("Save note");
    private final JButton delete = new JButton("Delete note");
    private final JLabel status = new JLabel(" ");
    private NotesVault vault;
    private boolean creating;

    private SecureNotesApp(Path path) {
        this.path = path;
        cards.add(lockedPanel(), LOCKED);
        cards.add(notesPanel(), UNLOCKED);
        window.setContentPane(cards);
        window.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        window.setMinimumSize(new Dimension(660, 450));
        window.pack();
        window.setLocationRelativeTo(null);
        showLocked();
    }

    public static void main(String[] args) {
        Path path = Path.of("data", "vault.dat");
        SwingUtilities.invokeLater(() -> new SecureNotesApp(path).window.setVisible(true));
    }

    private JPanel lockedPanel() {
        var panel = new JPanel(new BorderLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(28, 28, 28, 28));
        var form = new JPanel(new GridLayout(0, 1, 0, 8));
        prompt.setFont(prompt.getFont().deriveFont(Font.BOLD, 22f));
        form.add(prompt);
        var label = new JLabel("Passphrase");
        label.setLabelFor(passphrase);
        form.add(label);
        form.add(passphrase);
        confirmationLabel.setLabelFor(confirmation);
        form.add(confirmationLabel);
        form.add(confirmation);
        form.add(unlock);
        panel.add(form, BorderLayout.NORTH);
        unlock.addActionListener(event -> unlockVault());
        return panel;
    }

    private JPanel notesPanel() {
        var panel = new JPanel(new BorderLayout(0, 12));
        panel.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        var toolbar = new JPanel(new BorderLayout(12, 0));
        var newNote = new JButton("New note");
        var lock = new JButton("Lock vault");
        toolbar.add(newNote, BorderLayout.WEST);
        toolbar.add(lock, BorderLayout.EAST);
        panel.add(toolbar, BorderLayout.NORTH);

        notes.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        var renderer = new DefaultListCellRenderer();
        renderer.putClientProperty("html.disable", true);
        notes.setCellRenderer(renderer);
        notes.getAccessibleContext().setAccessibleName("Saved notes");
        var list = new JScrollPane(notes);
        list.setPreferredSize(new Dimension(175, 280));
        list.setBorder(BorderFactory.createTitledBorder("Saved notes"));
        panel.add(new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, list, editorPanel()), BorderLayout.CENTER);
        panel.add(status, BorderLayout.SOUTH);

        notes.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && notes.getSelectedIndex() >= 0) {
                showNote();
            }
        });
        newNote.addActionListener(event -> startNote());
        lock.addActionListener(event -> lockVault());
        add.addActionListener(event -> saveNote());
        delete.addActionListener(event -> deleteNote());
        return panel;
    }

    private JPanel editorPanel() {
        var editor = new JPanel(new BorderLayout(0, 8));
        editor.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 4));
        var titleLabel = new JLabel("Title");
        titleLabel.setLabelFor(title);
        var titlePanel = new JPanel(new BorderLayout(8, 0));
        titlePanel.add(titleLabel, BorderLayout.WEST);
        titlePanel.add(title, BorderLayout.CENTER);
        editor.add(titlePanel, BorderLayout.NORTH);
        body.setLineWrap(true);
        body.setWrapStyleWord(true);
        body.getAccessibleContext().setAccessibleName("Note text");
        var text = new JScrollPane(body);
        text.setBorder(BorderFactory.createTitledBorder("Note text"));
        editor.add(text, BorderLayout.CENTER);
        var actions = new JPanel(new BorderLayout(8, 0));
        actions.add(add, BorderLayout.WEST);
        actions.add(delete, BorderLayout.EAST);
        editor.add(actions, BorderLayout.SOUTH);
        return editor;
    }

    private void showLocked() {
        creating = Files.notExists(path);
        prompt.setText(creating ? "Create your vault" : "Unlock your vault");
        unlock.setText(creating ? "Create vault" : "Unlock");
        confirmationLabel.setVisible(creating);
        confirmation.setVisible(creating);
        setUnlockEnabled(true);
        layout.show(cards, LOCKED);
        window.getRootPane().setDefaultButton(unlock);
        passphrase.requestFocusInWindow();
    }

    private void unlockVault() {
        char[] password = passphrase.getPassword();
        char[] repeated = confirmation.getPassword();
        boolean matches = Arrays.equals(password, repeated);
        Arrays.fill(repeated, '\0');
        passphrase.setText("");
        confirmation.setText("");
        if (creating && !matches) {
            Arrays.fill(password, '\0');
            showError("The passphrases do not match.");
            return;
        }
        setUnlockEnabled(false);
        boolean create = creating;
        new SwingWorker<NotesVault, Void>() {
            @Override
            protected NotesVault doInBackground() throws IOException, GeneralSecurityException {
                try {
                    return NotesVault.unlock(path, password, create);
                } finally {
                    Arrays.fill(password, '\0');
                }
            }

            @Override
            protected void done() {
                try {
                    vault = get();
                    refreshTitles();
                    startNote();
                    window.getRootPane().setDefaultButton(null);
                    layout.show(cards, UNLOCKED);
                    title.requestFocusInWindow();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showError("Unlock was interrupted.");
                } catch (ExecutionException exception) {
                    showUnlockError(exception.getCause());
                } finally {
                    setUnlockEnabled(true);
                }
            }
        }.execute();
    }

    private void showUnlockError(Throwable error) {
        if (error instanceof IllegalArgumentException) {
            showError(error.getMessage());
        } else if (error instanceof GeneralSecurityException) {
            showError("Unable to unlock. Check your passphrase and vault file.");
        } else {
            showError("Unable to open the vault. Check the file and close other Secure Notes windows.");
        }
        showLocked();
    }

    private void setUnlockEnabled(boolean enabled) {
        passphrase.setEnabled(enabled);
        confirmation.setEnabled(enabled);
        unlock.setEnabled(enabled);
    }

    private void saveNote() {
        try {
            vault.add(title.getText(), body.getText());
            refreshTitles();
            notes.setSelectedIndex(titles.size() - 1);
            status.setText("Note saved.");
        } catch (IllegalArgumentException exception) {
            showError(exception.getMessage());
        } catch (IOException | GeneralSecurityException exception) {
            showError("Unable to save the note.");
        }
    }

    private void deleteNote() {
        int selected = notes.getSelectedIndex();
        if (selected < 0 || JOptionPane.showConfirmDialog(window, "Delete the selected note?",
                "Delete note", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) {
            return;
        }
        try {
            vault.delete(selected);
            refreshTitles();
            startNote();
            status.setText("Note deleted.");
        } catch (IOException | GeneralSecurityException exception) {
            showError("Unable to delete the note.");
        }
    }

    private void lockVault() {
        try {
            vault.close();
        } catch (IOException exception) {
            showError("Unable to release the vault file. Close the application.");
        } finally {
            vault = null;
            titles.clear();
            title.setText("");
            body.setText("");
            showLocked();
        }
    }

    private void refreshTitles() {
        titles.clear();
        for (NotesVault.Note note : vault.notes()) {
            titles.addElement(note.title());
        }
    }

    private void showNote() {
        NotesVault.Note note = vault.notes().get(notes.getSelectedIndex());
        title.setText(note.title());
        body.setText(note.body());
        body.setCaretPosition(0);
        setEditing(false);
        status.setText(" ");
    }

    private void startNote() {
        notes.clearSelection();
        title.setText("");
        body.setText("");
        setEditing(true);
        status.setText(" ");
        title.requestFocusInWindow();
    }

    private void setEditing(boolean editing) {
        title.setEditable(editing);
        body.setEditable(editing);
        add.setEnabled(editing);
        delete.setEnabled(!editing);
    }

    private void showError(String message) {
        JOptionPane.showMessageDialog(window, message, "Secure Notes", JOptionPane.ERROR_MESSAGE);
    }
}
