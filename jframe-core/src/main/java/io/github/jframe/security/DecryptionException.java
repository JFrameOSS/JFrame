package io.github.jframe.security;

import io.github.jframe.exception.JFrameException;

import java.io.Serial;

/** Thrown when a stored value cannot be decrypted. Never contains the value, plaintext or key material. */
public class DecryptionException extends JFrameException {

    @Serial
    private static final long serialVersionUID = 2784519036617248835L;

    /** Constructs a new {@code DecryptionException} with the supplied message. */
    public DecryptionException(final String message) {
        super(message);
    }

    /** Constructs a new {@code DecryptionException} with the supplied message and cause. */
    public DecryptionException(final String message, final Throwable cause) {
        super(message, cause);
    }
}
