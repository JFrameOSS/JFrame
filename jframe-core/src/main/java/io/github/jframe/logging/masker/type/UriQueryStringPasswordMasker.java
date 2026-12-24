package io.github.jframe.logging.masker.type;

import io.github.jframe.logging.masker.MaskedPasswordBuilder;
import io.github.jframe.logging.masker.Masker;

import static io.github.jframe.util.constants.Constants.Characters.*;

/**
 * Class that tries to mask a POST body or URI Query for password fields.
 */
public class UriQueryStringPasswordMasker implements Masker {

    private static final char[] VALUE_TERMINATORS = {
        AMPERSAND,
        QUOTE,
        LT,
        NEW_LINE,
        CARRIAGE_RETURN,
    };

    /**
     * {@inheritDoc}
     *
     * @param builder a "string builder" that builds a string without the password fields.
     * @return true if a password was masked, false otherwise.
     */
    @Override
    public boolean matches(final MaskedPasswordBuilder builder) {
        if (builder.currentCharIs(EQUAL)) {
            // Assumption: start of URI query string (post body).
            final int indexOfStartPassword = builder.getCurrentIndex();
            readUntilEndOfQueryParameterValue(builder);

            builder.maskPasswordAt(indexOfStartPassword + 1);
            return true;
        }

        return false;
    }

    /** Advances to the first value terminator, or to end of input. */
    private static void readUntilEndOfQueryParameterValue(final MaskedPasswordBuilder builder) {
        while (builder.hasNext() && !builder.currentCharIsOneOf(VALUE_TERMINATORS)) {
            builder.next();
        }
    }
}
