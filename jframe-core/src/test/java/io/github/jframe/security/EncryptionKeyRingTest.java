package io.github.jframe.security;

import io.github.support.UnitTest;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.stream.IntStream;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Unit tests for {@link EncryptionKeyRing}. Plain {@code javax.crypto} fixes the stored format, independently of the implementation.
 */
@DisplayName("Unit Test - Encryption Key Ring")
class EncryptionKeyRingTest extends UnitTest {

    private static final String CURRENT_ID = "current";
    private static final String OLDER_ID = "older";
    private static final String SEPARATOR = ":";
    private static final String PLAINTEXT = "Pässwörd für 東京 🔑";

    private static final int NONCE_LENGTH = 12;
    private static final int TAG_LENGTH = 16;

    private static final byte[] CURRENT_KEY = aKey("current-secret-", 32);
    private static final byte[] OLDER_KEY = aKey("older-secret-", 24);
    private static final byte[] LEGACY_KEY = aKey("legacy-secret-", 16);

    @ParameterizedTest
    @ValueSource(
        strings = {
            "",
            "plain text",
            PLAINTEXT
        }
    )
    @DisplayName("Should return original text when encrypted value is decrypted")
    void shouldReturnOriginalTextWhenEncryptedValueIsDecrypted(final String plaintext) {
        // Given: A value encrypted with the current key
        final EncryptionKeyRing keyRing = aKeyRing();
        final String encrypted = keyRing.encrypt(plaintext);

        // When: Decrypting the value
        final String decrypted = keyRing.decrypt(encrypted);

        // Then: The original text returns
        assertThat(decrypted, is(equalTo(plaintext)));
    }

    @ParameterizedTest(name = "case {index}")
    @ValueSource(
        strings = {
            // High surrogate at the end, high surrogate before text, low surrogate, reversed pair
            "secret\uD83D",
            "\uD83Dsecret",
            "secret\uDD11",
            "secret\uDD11\uD83D"
        }
    )
    @DisplayName("Should refuse to encrypt without echoing text when it has an unpaired surrogate")
    void shouldRefuseToEncryptWithoutEchoingTextWhenItHasUnpairedSurrogate(final String plaintext) {
        // Given: A key ring
        final EncryptionKeyRing keyRing = aKeyRing();

        // When: Encrypting text that UTF-8 cannot represent
        final IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> keyRing.encrypt(plaintext)
        );

        // Then: Neither the exception nor its causes reveal the text
        assertThat(ExceptionUtils.getStackTrace(exception), not(containsString("secret")));
    }

    @Test
    @DisplayName("Should give different output when same text is encrypted twice")
    void shouldGiveDifferentOutputWhenSameTextIsEncryptedTwice() {
        // Given: A key ring
        final EncryptionKeyRing keyRing = aKeyRing();

        // When: Encrypting the same text twice
        final String first = keyRing.encrypt(PLAINTEXT);
        final String second = keyRing.encrypt(PLAINTEXT);

        // Then: The outputs differ
        assertThat(first, is(not(equalTo(second))));
    }

    @ParameterizedTest
    @CsvSource(
        {
            "k, 16",
            "Key_2026-12, 24",
            "abcdefghijklmnopqrstuvwxyz_-0189, 32"
        }
    )
    @DisplayName("Should write agreed format with current key when older and legacy keys are configured")
    void shouldWriteAgreedFormatWithCurrentKeyWhenOlderAndLegacyKeysAreConfigured(final String keyId, final int keyLength)
        throws GeneralSecurityException {
        // Given: A key ring with a current, older and legacy key
        final byte[] currentKey = aKey("format-secret-", keyLength);
        final EncryptionKeyRing keyRing = EncryptionKeyRing.builder(keyId, currentKey)
            .olderKey(OLDER_ID, OLDER_KEY)
            .legacyKey(LEGACY_KEY)
            .build();

        // When: Encrypting a value
        final String encrypted = keyRing.encrypt(PLAINTEXT);

        // Then: It carries the current key id, and plain AES-GCM authenticating that id can read it
        assertThat(encrypted, startsWith(keyId + SEPARATOR));
        final byte[] payload = Base64.getDecoder().decode(encrypted.substring(keyId.length() + 1));
        assertThat(payload.length, is(NONCE_LENGTH + utf8(PLAINTEXT).length + TAG_LENGTH));

        final Cipher cipher = aCipher(Cipher.DECRYPT_MODE, currentKey, Arrays.copyOf(payload, NONCE_LENGTH));
        cipher.updateAAD(utf8(keyId));
        final byte[] decrypted = cipher.doFinal(payload, NONCE_LENGTH, payload.length - NONCE_LENGTH);
        assertThat(new String(decrypted, StandardCharsets.UTF_8), is(equalTo(PLAINTEXT)));
    }

    @Test
    @DisplayName("Should decrypt value when it was written with older configured key")
    void shouldDecryptValueWhenItWasWrittenWithOlderConfiguredKey() {
        // Given: A value written when the older key was still current
        final String encrypted = EncryptionKeyRing.builder(OLDER_ID, OLDER_KEY).build().encrypt(PLAINTEXT);

        // When: Decrypting it after rotation
        final String decrypted = aKeyRing().decrypt(encrypted);

        // Then: The original text returns
        assertThat(decrypted, is(equalTo(PLAINTEXT)));
    }

    @Test
    @DisplayName("Should decrypt value without key id when legacy key is configured")
    void shouldDecryptValueWithoutKeyIdWhenLegacyKeyIsConfigured() throws GeneralSecurityException {
        // Given: A value in the existing consumer format
        final String legacyValue = aLegacyValue(LEGACY_KEY);

        // When: Decrypting the value
        final String decrypted = aKeyRing().decrypt(legacyValue);

        // Then: The original text returns
        assertThat(decrypted, is(equalTo(PLAINTEXT)));
    }

    @ParameterizedTest(name = "byte {0}")
    @ValueSource(
        ints = {
            // Nonce, ciphertext and tag
            0,
            NONCE_LENGTH,
            -1
        }
    )
    @DisplayName("Should fail without revealing secrets when value is tampered with")
    void shouldFailWithoutRevealingSecretsWhenValueIsTamperedWith(final int position) {
        // Given: An encrypted value with one changed bit
        final EncryptionKeyRing keyRing = aKeyRing();
        final String prefix = CURRENT_ID + SEPARATOR;
        final byte[] payload = Base64.getDecoder().decode(keyRing.encrypt(PLAINTEXT).substring(prefix.length()));
        payload[Math.floorMod(position, payload.length)] ^= 1;
        final String tampered = prefix + Base64.getEncoder().encodeToString(payload);

        // When: Decrypting the value
        final DecryptionException exception = assertThrows(DecryptionException.class, () -> keyRing.decrypt(tampered));

        // Then: Neither the exception nor its causes reveal the plaintext or key
        final String trace = ExceptionUtils.getStackTrace(exception);
        assertThat(trace, not(containsString(PLAINTEXT)));
        assertRevealsNoKey(trace, CURRENT_KEY);
    }

    @Test
    @DisplayName("Should fail when key id is unknown")
    void shouldFailWhenKeyIdIsUnknown() {
        // Given: A value written with a key that is not configured
        final String encrypted = EncryptionKeyRing.builder("removed", CURRENT_KEY).build().encrypt(PLAINTEXT);

        // When: Decrypting the value
        final DecryptionException exception = assertThrows(DecryptionException.class, () -> aKeyRing().decrypt(encrypted));

        // Then: The message does not name the key id, which could be unencrypted text
        assertThat(exception.getMessage(), not(containsString("removed")));
    }

    @Test
    @DisplayName("Should fail when value has no key id and no legacy key is configured")
    void shouldFailWhenValueHasNoKeyIdAndNoLegacyKeyIsConfigured() throws GeneralSecurityException {
        // Given: A value without key id, written with the current key bytes
        final EncryptionKeyRing keyRing = EncryptionKeyRing.builder(CURRENT_ID, CURRENT_KEY).build();
        final String legacyValue = aLegacyValue(CURRENT_KEY);

        // When & Then: Decrypting the value fails
        assertThrows(DecryptionException.class, () -> keyRing.decrypt(legacyValue));
    }

    @ParameterizedTest(name = "new prefix \"{0}\"")
    @ValueSource(
        strings = {
            OLDER_ID + SEPARATOR,
            ""
        }
    )
    @DisplayName("Should fail when key id is swapped or removed even though all keys are identical")
    void shouldFailWhenKeyIdIsSwappedOrRemovedEvenThoughAllKeysAreIdentical(final String newPrefix) {
        // Given: One key used as current, older and legacy key, and a value whose key id is replaced
        final EncryptionKeyRing keyRing = EncryptionKeyRing.builder(CURRENT_ID, CURRENT_KEY)
            .olderKey(OLDER_ID, CURRENT_KEY)
            .legacyKey(CURRENT_KEY)
            .build();
        final String encrypted = keyRing.encrypt(PLAINTEXT);
        final String altered = newPrefix + encrypted.substring(CURRENT_ID.length() + 1);

        // When & Then: Decrypting the value fails
        assertThrows(DecryptionException.class, () -> keyRing.decrypt(altered));
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(
        strings = {
            "",
            ":",
            "current:",
            // Invalid Base64
            "never encrypted!",
            "current:never encrypted!",
            // 11 bytes: shorter than the nonce
            "AAAAAAAAAAAAAAA=",
            "current:AAAAAAAAAAAAAAA=",
            // 27 bytes: one short of nonce and tag
            "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
            "current:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
        }
    )
    @DisplayName("Should fail without echoing value when it is malformed")
    void shouldFailWithoutEchoingValueWhenItIsMalformed(final String malformed) {
        // Given: A key ring with a legacy key, so unmarked values are read too
        final EncryptionKeyRing keyRing = aKeyRing();

        // When: Decrypting the malformed value
        final DecryptionException exception = assertThrows(DecryptionException.class, () -> keyRing.decrypt(malformed));

        // Then: Text that was never encrypted does not end up in the exception
        assertThat(ExceptionUtils.getStackTrace(exception), not(containsString("never encrypted!")));
    }

    @ParameterizedTest
    @ValueSource(
        ints = {
            15,
            20,
            33
        }
    )
    @DisplayName("Should refuse creation without echoing key when key length is invalid")
    void shouldRefuseCreationWithoutEchoingKeyWhenKeyLengthIsInvalid(final int length) {
        // Given: A key of invalid length
        final byte[] key = aKey("invalid-secret-", length);

        // When: Using it as current, older or legacy key
        final Exception current = assertThrows(
            IllegalArgumentException.class,
            () -> EncryptionKeyRing.builder(CURRENT_ID, key).build()
        );
        final Exception older = assertThrows(
            IllegalArgumentException.class,
            () -> EncryptionKeyRing.builder(CURRENT_ID, CURRENT_KEY).olderKey(OLDER_ID, key).build()
        );
        final Exception legacy = assertThrows(
            IllegalArgumentException.class,
            () -> EncryptionKeyRing.builder(CURRENT_ID, CURRENT_KEY).legacyKey(key).build()
        );

        // Then: No exception reveals the key
        assertRevealsNoKey(ExceptionUtils.getStackTrace(current), key);
        assertRevealsNoKey(ExceptionUtils.getStackTrace(older), key);
        assertRevealsNoKey(ExceptionUtils.getStackTrace(legacy), key);
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(
        strings = {
            "",
            "with:colon",
            "with space",
            "kéy",
            "newline\n",
            // 33 characters
            "abcdefghijklmnopqrstuvwxyz_-01234"
        }
    )
    @DisplayName("Should refuse creation when key id is invalid")
    void shouldRefuseCreationWhenKeyIdIsInvalid(final String keyId) {
        // Given: An invalid key id

        // When & Then: Using it for the current or an older key fails
        assertThrows(
            IllegalArgumentException.class,
            () -> EncryptionKeyRing.builder(keyId, CURRENT_KEY).build()
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> EncryptionKeyRing.builder(CURRENT_ID, CURRENT_KEY).olderKey(keyId, OLDER_KEY).build()
        );
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
            CURRENT_ID,
            OLDER_ID
        }
    )
    @DisplayName("Should refuse creation when key id is already used")
    void shouldRefuseCreationWhenKeyIdIsAlreadyUsed(final String duplicateId) {
        // Given: A current and an older key id

        // When & Then: Adding another key with either id fails
        assertThrows(
            IllegalArgumentException.class,
            () -> EncryptionKeyRing.builder(CURRENT_ID, CURRENT_KEY)
                .olderKey(OLDER_ID, OLDER_KEY)
                .olderKey(duplicateId, LEGACY_KEY)
                .build()
        );
    }

    @Test
    @DisplayName("Should refuse legacy key when one is already set")
    void shouldRefuseLegacyKeyWhenOneIsAlreadySet() {
        // Given: A builder with a legacy key
        final EncryptionKeyRing.Builder builder = EncryptionKeyRing.builder(CURRENT_ID, CURRENT_KEY).legacyKey(LEGACY_KEY);

        // When & Then: Setting another legacy key fails
        assertThrows(IllegalArgumentException.class, () -> builder.legacyKey(OLDER_KEY));
    }

    @Test
    @DisplayName("Should keep working when key arrays and builder change after creation")
    void shouldKeepWorkingWhenKeyArraysAndBuilderChangeAfterCreation() throws GeneralSecurityException {
        // Given: A key ring created from arrays the caller still holds
        final byte[] currentKey = CURRENT_KEY.clone();
        final byte[] olderKey = OLDER_KEY.clone();
        final byte[] legacyKey = LEGACY_KEY.clone();
        final EncryptionKeyRing.Builder builder = EncryptionKeyRing.builder(CURRENT_ID, currentKey)
            .olderKey(OLDER_ID, olderKey)
            .legacyKey(legacyKey);
        final EncryptionKeyRing keyRing = builder.build();
        final String olderValue = EncryptionKeyRing.builder(OLDER_ID, OLDER_KEY).build().encrypt(PLAINTEXT);
        final String addedValue = EncryptionKeyRing.builder("added", OLDER_KEY).build().encrypt(PLAINTEXT);

        // When: Clearing the arrays and reusing the builder
        Arrays.fill(currentKey, (byte) 0);
        Arrays.fill(olderKey, (byte) 0);
        Arrays.fill(legacyKey, (byte) 0);
        builder.olderKey("added", OLDER_KEY);

        // Then: The key ring still uses exactly its original keys
        assertThat(aKeyRing().decrypt(keyRing.encrypt(PLAINTEXT)), is(equalTo(PLAINTEXT)));
        assertThat(keyRing.decrypt(olderValue), is(equalTo(PLAINTEXT)));
        assertThat(keyRing.decrypt(aLegacyValue(LEGACY_KEY)), is(equalTo(PLAINTEXT)));
        assertThrows(DecryptionException.class, () -> keyRing.decrypt(addedValue));
    }

    @Test
    @DisplayName("Should return original texts when used by several threads")
    void shouldReturnOriginalTextsWhenUsedBySeveralThreads() {
        // Given: One shared key ring
        final EncryptionKeyRing keyRing = aKeyRing();

        // When: Encrypting and decrypting different texts in parallel
        final boolean allReturned = IntStream.range(0, 2_000)
            .parallel()
            .mapToObj(number -> PLAINTEXT + number)
            .allMatch(text -> text.equals(keyRing.decrypt(keyRing.encrypt(text))));

        // Then: Every original text returns
        assertThat(allReturned, is(true));
    }

    @Test
    @DisplayName("Should not reveal keys when key ring or builder is printed")
    void shouldNotRevealKeysWhenKeyRingOrBuilderIsPrinted() {
        // Given: A builder and key ring with all kinds of keys
        final EncryptionKeyRing.Builder builder = EncryptionKeyRing.builder(CURRENT_ID, CURRENT_KEY)
            .olderKey(OLDER_ID, OLDER_KEY)
            .legacyKey(LEGACY_KEY);

        // When: Printing both
        final String printed = builder + " " + builder.build();

        // Then: No key is visible
        assertRevealsNoKey(printed, CURRENT_KEY);
        assertRevealsNoKey(printed, OLDER_KEY);
        assertRevealsNoKey(printed, LEGACY_KEY);
    }

    private static EncryptionKeyRing aKeyRing() {
        return EncryptionKeyRing.builder(CURRENT_ID, CURRENT_KEY)
            .olderKey(OLDER_ID, OLDER_KEY)
            .legacyKey(LEGACY_KEY)
            .build();
    }

    private static byte[] aKey(final String text, final int length) {
        return utf8(text.repeat(length).substring(0, length));
    }

    private static String aLegacyValue(final byte[] key) throws GeneralSecurityException {
        final byte[] nonce = utf8("fixed-nonce!");
        final byte[] encrypted = aCipher(Cipher.ENCRYPT_MODE, key, nonce).doFinal(utf8(PLAINTEXT));
        final byte[] payload = ByteBuffer.allocate(nonce.length + encrypted.length).put(nonce).put(encrypted).array();
        return Base64.getEncoder().encodeToString(payload);
    }

    private static Cipher aCipher(final int mode, final byte[] key, final byte[] nonce) throws GeneralSecurityException {
        final Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_LENGTH * Byte.SIZE, nonce));
        return cipher;
    }

    private static byte[] utf8(final String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static void assertRevealsNoKey(final String text, final byte[] key) {
        assertThat(text, not(containsString(new String(key, StandardCharsets.UTF_8))));
        assertThat(text, not(containsString(Base64.getEncoder().encodeToString(key))));
        assertThat(text, not(containsString(HexFormat.of().formatHex(key))));
        assertThat(text, not(containsString(Arrays.toString(key))));
    }
}
