package io.github.jframe.logging.ecs;

/** Clears the delegate field on close. */
public class AutoCloseableEcsFieldImpl implements AutoCloseableEcsField {

    private final EcsField delegate;

    /** Wraps {@code delegate}. */
    public AutoCloseableEcsFieldImpl(final EcsField delegate) {
        this.delegate = delegate;
    }

    @Override
    public String getKey() {
        return delegate.getKey();
    }

    @Override
    public boolean matches(final String key) {
        return delegate.matches(key);
    }

    @Override
    public void close() {
        EcsFields.clear(this);
    }
}
