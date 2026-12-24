package io.github.jframe.logging.ecs;


import java.util.Collection;

import static io.github.jframe.logging.ecs.EcsFields.tagCloseable;


/** An {@link EcsField} that is cleared on close. */
public interface AutoCloseableEcsField extends EcsField, AutoCloseable {

    /** Also sets {@code field}; closing closes both. */
    default AutoCloseableEcsField and(final EcsField field, final Enum<?> value) {
        return new CompoundAutoCloseableEcsField(this, tagCloseable(field, value));
    }

    /** Also sets {@code field}; closing closes both. */
    default AutoCloseableEcsField and(final EcsField field, final int value) {
        return new CompoundAutoCloseableEcsField(this, tagCloseable(field, value));
    }

    /** Also sets {@code field}; closing closes both. */
    default AutoCloseableEcsField and(final EcsField field, final long value) {
        return and(field, String.valueOf(value));
    }

    /** Also sets {@code field}; closing closes both. */
    default AutoCloseableEcsField and(final EcsField field, final String value) {
        return new CompoundAutoCloseableEcsField(this, tagCloseable(field, value));
    }

    /** Also sets {@code field}; closing closes both. */
    default AutoCloseableEcsField and(final EcsField field, final Collection<String> value) {
        return new CompoundAutoCloseableEcsField(this, tagCloseable(field, value));
    }

    @Override
    void close();
}
