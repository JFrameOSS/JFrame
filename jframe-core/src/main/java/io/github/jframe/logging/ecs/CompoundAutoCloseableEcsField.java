package io.github.jframe.logging.ecs;


import static java.util.Objects.requireNonNull;

/** Closes several fields at once. */
public class CompoundAutoCloseableEcsField implements AutoCloseableEcsField {

    private final AutoCloseableEcsField[] fields;

    /** Closes the given, never {@code null}, {@code fields}. */
    public CompoundAutoCloseableEcsField(final AutoCloseableEcsField... fields) {
        this.fields = requireNonNull(fields);
    }

    @Override
    public void close() {
        for (final AutoCloseableEcsField field : fields) {
            field.close();
        }
    }

    @Override
    public String getKey() {
        return "compound[" + fields.length + "]";
    }
}
