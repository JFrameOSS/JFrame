package io.github.jframe.logging.model;

import lombok.experimental.UtilityClass;

import java.util.Objects;
import java.util.UUID;

/** Class that holds a transaction id in a ThreadLocal. */
@UtilityClass
public class TransactionId {

    /** Inherited by child threads. */
    private static final ThreadLocal<UUID> UUID_THREAD_LOCAL = new InheritableThreadLocal<>();

    /** Returns the id, or {@code null} if not set. */
    public static String get() {
        return Objects.toString(UUID_THREAD_LOCAL.get(), null);
    }

    /** Sets the id. */
    public static void set(final UUID value) {
        UUID_THREAD_LOCAL.set(value);
    }

    /** Removes the id. */
    public static void remove() {
        UUID_THREAD_LOCAL.remove();
    }
}
