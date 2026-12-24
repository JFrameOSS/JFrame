package io.github.jframe.security;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Encrypts text with the current key and decrypts it with any configured key. Immutable and thread-safe.
 *
 * <p>Output: {@code <keyId>:<Base64 of nonce, ciphertext and tag>}, using AES-GCM with the key id authenticated.
 *
 * <p>Rotate to a new key well before 2<sup>32</sup> encryptions with one key.
 */
public final class EncryptionKeyRing {

    private static final char SEPARATOR = ':';
    private static final int NONCE_LENGTH = 12;
    private static final int TAG_LENGTH = 16;
    private static final Pattern KEY_ID_PATTERN = Pattern.compile("[A-Za-z0-9_-]{1,32}");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final String currentKeyId;
    private final Map<String, SecretKey> keys;
    private final SecretKey legacyKey;

    private EncryptionKeyRing(final Builder builder) {
        this.currentKeyId = builder.currentKeyId;
        this.keys = Map.copyOf(builder.keys);
        this.legacyKey = builder.legacy;
    }

    /**
     * Starts a key ring with the key used for all new values.
     *
     * @param currentKeyId 1 to 32 letters, digits, underscores or hyphens
     * @param currentKey   16, 24 or 32 bytes
     * @throws IllegalArgumentException if the key id or key is invalid
     */
    public static Builder builder(final String currentKeyId, final byte[] currentKey) {
        return new Builder(currentKeyId, currentKey);
    }

    /**
     * Encrypts the text with the current key and a fresh nonce.
     *
     * @throws IllegalArgumentException if the text contains an unpaired surrogate
     */
    public String encrypt(final String plaintext) {
        if (!StandardCharsets.UTF_8.newEncoder().canEncode(plaintext)) {
            throw new IllegalArgumentException("Text contains an unpaired surrogate");
        }
        final byte[] nonce = new byte[NONCE_LENGTH];
        RANDOM.nextBytes(nonce);
        try {
            final Cipher cipher = createCipher(Cipher.ENCRYPT_MODE, keys.get(currentKeyId), nonce);
            cipher.updateAAD(utf8(currentKeyId));
            final byte[] encrypted = cipher.doFinal(utf8(plaintext));
            final byte[] payload = ByteBuffer.allocate(NONCE_LENGTH + encrypted.length).put(nonce).put(encrypted).array();
            return currentKeyId + SEPARATOR + Base64.getEncoder().encodeToString(payload);
        } catch (final GeneralSecurityException exception) {
            throw new IllegalStateException("AES-GCM encryption failed", exception);
        }
    }

    /**
     * Decrypts a value with the key it names, or with the legacy key if it has no key id.
     *
     * @throws DecryptionException if the value is malformed or altered, or its key is not configured
     */
    public String decrypt(final String value) {
        final int separator = value.indexOf(SEPARATOR);
        if (separator < 0) {
            if (legacyKey == null) {
                throw new DecryptionException("Value has no key id and no legacy key is configured");
            }
            return decrypt(value, legacyKey, new byte[0]);
        }
        final String keyId = value.substring(0, separator);
        if (!KEY_ID_PATTERN.matcher(keyId).matches()) {
            throw new DecryptionException("Value has an invalid key id");
        }
        final SecretKey key = keys.get(keyId);
        if (key == null) {
            throw new DecryptionException("No key is configured for the value's key id");
        }
        return decrypt(value.substring(separator + 1), key, utf8(keyId));
    }

    private static String decrypt(final String encoded, final SecretKey key, final byte[] authenticatedData) {
        final byte[] payload = decode(encoded);
        if (payload.length < NONCE_LENGTH + TAG_LENGTH) {
            throw new DecryptionException("Encrypted value is too short");
        }
        try {
            final Cipher cipher = createCipher(Cipher.DECRYPT_MODE, key, payload);
            cipher.updateAAD(authenticatedData);
            final byte[] decrypted = cipher.doFinal(payload, NONCE_LENGTH, payload.length - NONCE_LENGTH);
            return new String(decrypted, StandardCharsets.UTF_8);
        } catch (final GeneralSecurityException exception) {
            throw new DecryptionException("Value was altered or encrypted with a different key", exception);
        }
    }

    /** Omits the cause, because its message echoes input. */
    @SuppressWarnings("PMD.PreserveStackTrace")
    private static byte[] decode(final String encoded) {
        try {
            return Base64.getDecoder().decode(encoded);
        } catch (final IllegalArgumentException exception) {
            throw new DecryptionException("Encrypted value is not valid Base64");
        }
    }

    private static Cipher createCipher(final int mode, final SecretKey key, final byte[] nonceSource) throws GeneralSecurityException {
        final Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(TAG_LENGTH * Byte.SIZE, nonceSource, 0, NONCE_LENGTH));
        return cipher;
    }

    private static byte[] utf8(final String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    /** Collects and validates the keys of an {@link EncryptionKeyRing}. */
    public static final class Builder {

        private final String currentKeyId;
        private final Map<String, SecretKey> keys = new HashMap<>();
        private SecretKey legacy;

        private Builder(final String currentKeyId, final byte[] currentKey) {
            this.currentKeyId = currentKeyId;
            addKey(currentKeyId, currentKey);
        }

        /**
         * Adds a key that only decrypts existing values.
         *
         * @throws IllegalArgumentException if the key id is invalid or already used, or the key is invalid
         */
        public Builder olderKey(final String keyId, final byte[] key) {
            addKey(keyId, key);
            return this;
        }

        /**
         * Sets the key that decrypts values without a key id.
         *
         * @throws IllegalArgumentException if the key is invalid or a legacy key is already set
         */
        public Builder legacyKey(final byte[] key) {
            if (legacy != null) {
                throw new IllegalArgumentException("Legacy key is already set");
            }
            legacy = toSecretKey(key);
            return this;
        }

        /** Creates the key ring. Later changes to this builder do not affect it. */
        public EncryptionKeyRing build() {
            return new EncryptionKeyRing(this);
        }

        private void addKey(final String keyId, final byte[] key) {
            if (keyId == null || !KEY_ID_PATTERN.matcher(keyId).matches()) {
                throw new IllegalArgumentException("Key id must match " + KEY_ID_PATTERN);
            }
            if (keys.putIfAbsent(keyId, toSecretKey(key)) != null) {
                throw new IllegalArgumentException("Key id '" + keyId + "' is already used");
            }
        }

        private static SecretKey toSecretKey(final byte[] key) {
            if (key == null || key.length != 16 && key.length != 24 && key.length != 32) {
                throw new IllegalArgumentException("Key must be 16, 24 or 32 bytes");
            }
            return new SecretKeySpec(key, "AES");
        }
    }
}
