package io.github.jframe.logging.masker;

import lombok.Getter;

import static java.util.Objects.requireNonNull;

/**
 * A string visitor that builds the same string, but then with masked passwords.
 */
public class MaskedPasswordBuilder {

    private static final String MASKED_PASSWORD = "***";

    private final String pattern;

    private final String stringToMask;

    @Getter
    private int currentIndex;

    private int savedCurrentIndex;

    /** Start of the input not yet appended to the result. */
    private int lastAddedIndex;

    @SuppressWarnings("PMD.AvoidStringBufferField")
    private final StringBuilder result = new StringBuilder();

    /**
     * Creates a builder that masks {@code pattern} fields.
     *
     * @param stringToMask the string to mask
     * @param pattern      the field name to mask
     */
    public MaskedPasswordBuilder(final String stringToMask, final String pattern) {
        this.stringToMask = requireNonNull(stringToMask);
        this.pattern = requireNonNull(pattern);
    }

    /** Returns whether there are more characters. */
    public boolean hasNext() {
        return currentIndex < stringToMask.length();
    }

    /** Advances to the next character. */
    public void next() {
        currentIndex++;
    }

    /** Returns whether the current character is one of {@code choices}. */
    public boolean currentCharIsOneOf(final char... choices) {
        for (final char choice : choices) {
            if (currentCharIs(choice)) {
                return true;
            }
        }
        return false;
    }

    /** Returns whether the current character is {@code character}; {@code false} at end of input. */
    public boolean currentCharIs(final char character) {
        return hasNext() && stringToMask.charAt(currentIndex) == character;
    }

    /** Returns whether the current character is whitespace; {@code false} at end of input. */
    public boolean currentCharIsWhitespace() {
        return hasNext() && Character.isWhitespace(stringToMask.charAt(currentIndex));
    }

    /** Saves the current index for {@link #reset}. */
    public void mark() {
        savedCurrentIndex = currentIndex;
    }

    /** Returns to the index saved by {@link #mark}. */
    public void reset() {
        currentIndex = savedCurrentIndex;
    }

    /** Masks from {@code index} up to the current character. */
    public void maskPasswordAt(final int index) {
        result.append(stringToMask, lastAddedIndex, index).append(MASKED_PASSWORD);
        lastAddedIndex = currentIndex;
    }

    /** Moves past the next case-insensitive occurrence of the pattern; {@code false} if none. */
    public boolean findNextPassword() {
        final int lastStart = stringToMask.length() - pattern.length();
        for (int index = currentIndex; index <= lastStart; index++) {
            if (stringToMask.regionMatches(true, index, pattern, 0, pattern.length())) {
                currentIndex = index + pattern.length();
                return true;
            }
        }
        return false;
    }

    /** Returns the masked string. */
    public String build() {
        return result.append(stringToMask.substring(lastAddedIndex)).toString();
    }
}
