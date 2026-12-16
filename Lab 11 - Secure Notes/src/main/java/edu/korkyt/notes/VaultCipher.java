package edu.korkyt.notes;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

final class VaultCipher {
    private static final byte[] FORMAT = {'S', 'N', 'O', 'T', 1};
    private static final int SALT_BYTES = 16;
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int HEADER_BYTES = FORMAT.length + SALT_BYTES + NONCE_BYTES;
    private static final int PBKDF2_ROUNDS = 600_000;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final byte[] salt;
    private final SecretKey key;

    private VaultCipher(char[] passphrase, byte[] salt) throws GeneralSecurityException {
        this.salt = salt;
        var spec = new PBEKeySpec(passphrase, salt, PBKDF2_ROUNDS, 256);
        try {
            byte[] derived = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            try {
                key = new SecretKeySpec(derived, "AES");
            } finally {
                Arrays.fill(derived, (byte) 0);
            }
        } finally {
            spec.clearPassword();
        }
    }

    static VaultCipher create(char[] passphrase) throws GeneralSecurityException {
        byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);
        return new VaultCipher(passphrase, salt);
    }

    static VaultCipher open(char[] passphrase, byte[] file) throws GeneralSecurityException {
        if (file.length < HEADER_BYTES + TAG_BITS / Byte.SIZE ||
                !Arrays.equals(file, 0, FORMAT.length, FORMAT, 0, FORMAT.length)) {
            throw new GeneralSecurityException("Invalid vault format.");
        }
        return new VaultCipher(passphrase, Arrays.copyOfRange(file, FORMAT.length, FORMAT.length + SALT_BYTES));
    }

    byte[] encrypt(byte[] cleartext) throws GeneralSecurityException {
        byte[] nonce = new byte[NONCE_BYTES];
        RANDOM.nextBytes(nonce);
        byte[] header = ByteBuffer.allocate(HEADER_BYTES).put(FORMAT).put(salt).put(nonce).array();
        byte[] encrypted = cipher(Cipher.ENCRYPT_MODE, header).doFinal(cleartext);
        return ByteBuffer.allocate(header.length + encrypted.length).put(header).put(encrypted).array();
    }

    byte[] decrypt(byte[] file) throws GeneralSecurityException {
        byte[] header = Arrays.copyOf(file, HEADER_BYTES);
        return cipher(Cipher.DECRYPT_MODE, header).doFinal(file, HEADER_BYTES, file.length - HEADER_BYTES);
    }

    private Cipher cipher(int mode, byte[] header) throws GeneralSecurityException {
        byte[] nonce = Arrays.copyOfRange(header, HEADER_BYTES - NONCE_BYTES, HEADER_BYTES);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, nonce));
        cipher.updateAAD(header);
        return cipher;
    }
}
