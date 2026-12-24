package io.github.jframe.datasource.search.fields;

import io.github.jframe.datasource.search.SearchType;
import io.github.jframe.datasource.search.model.SearchCriterium;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

import java.io.Serial;
import java.math.BigDecimal;
import java.util.regex.Pattern;

/**
 * Indicates the search criterium is a decimal field.
 */
@Getter
@Setter
@EqualsAndHashCode(callSuper = true)
public final class DecimalField extends SearchCriterium {

    @Serial
    private static final long serialVersionUID = 7340912586614027395L;

    private static final Pattern FORMAT = Pattern.compile("[+-]?[0-9]+(?:\\.[0-9]+)?");

    private BigDecimal value;

    /**
     * default constructor.
     *
     * @param columnName connected database column name.
     * @param value      the decimal value without exponent, optionally prefixed with {@code !}.
     * @throws InvalidFieldValueException when the value is missing or malformed.
     */
    public DecimalField(final String columnName, final String value) {
        super(columnName, SearchType.DECIMAL);
        final boolean inverse = value != null && value.startsWith("!");
        final String text = inverse ? value.substring(1) : value;
        if (text == null || !FORMAT.matcher(text).matches()) {
            throw new InvalidFieldValueException("Invalid decimal value", value);
        }
        setInverse(inverse);
        this.value = new BigDecimal(text);
    }
}
