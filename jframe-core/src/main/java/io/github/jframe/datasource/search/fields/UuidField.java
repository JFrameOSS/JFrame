package io.github.jframe.datasource.search.fields;

import io.github.jframe.datasource.search.SearchType;
import io.github.jframe.datasource.search.model.SearchCriterium;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

import java.io.Serial;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Indicates the search criterium is a UUID field.
 */
@Getter
@Setter
@EqualsAndHashCode(callSuper = true)
public final class UuidField extends SearchCriterium {

    @Serial
    private static final long serialVersionUID = 5127740938216650173L;

    private static final Pattern FORMAT = Pattern.compile("[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");

    private UUID value;

    /**
     * default constructor.
     *
     * @param columnName connected database column name.
     * @param value      the full 36-character UUID, optionally prefixed with {@code !}.
     * @throws InvalidFieldValueException when the value is missing or malformed.
     */
    public UuidField(final String columnName, final String value) {
        super(columnName, SearchType.UUID);
        final boolean inverse = value != null && value.startsWith("!");
        final String text = inverse ? value.substring(1) : value;
        if (text == null || !FORMAT.matcher(text).matches()) {
            throw new InvalidFieldValueException("Invalid UUID value", value);
        }
        setInverse(inverse);
        this.value = UUID.fromString(text);
    }
}
