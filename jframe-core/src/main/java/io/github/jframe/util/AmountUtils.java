package io.github.jframe.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

import static java.util.Objects.isNull;

/** Normalises {@link BigDecimal} amounts before persistence or comparison; not a display formatter. */
public final class AmountUtils {

    private AmountUtils() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Normalises to a minimum scale of 2 without rounding: {@code 1.500} becomes {@code 1.50}, {@code 1.2345} stays.
     *
     * @param value the amount, may be {@code null}
     * @return the normalised amount, or {@code null}
     */
    public static BigDecimal normalizeAmount(final BigDecimal value) {
        if (isNull(value)) {
            return null;
        }
        final BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 2 ? stripped.setScale(2, RoundingMode.UNNECESSARY) : stripped;
    }
}
