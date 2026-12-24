package io.github.jframe.util.mapper;


import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;

import com.fasterxml.jackson.annotation.JsonInclude;

import static java.util.Objects.isNull;

/**
 * Utility class for serializing and deserializing objects to and from JSON.
 */
@Slf4j
@UtilityClass
public class ObjectMappers {

    private static final ObjectMapper MAPPER = createObjectMapper();

    private static ObjectMapper createObjectMapper() {
        return JsonMapper.builder()
            .changeDefaultPropertyInclusion(include -> include.withValueInclusion(JsonInclude.Include.ALWAYS))
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .disable(SerializationFeature.INDENT_OUTPUT)
            .disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS, DateTimeFeature.WRITE_DATE_TIMESTAMPS_AS_NANOSECONDS)
            .propertyNamingStrategy(PropertyNamingStrategies.LOWER_CAMEL_CASE)
            .build();
    }

    /**
     * Serializes an object to JSON.
     *
     * @param object the object to serialize
     * @return the JSON representation of the object, or an empty string if the object is null
     */
    public static String toJson(final Object object) {
        try {
            return isNull(object)
                ? ""
                : MAPPER.writeValueAsString(object);
        } catch (final JacksonException exception) {
            log.error("Failed to serialize object to JSON: {}", object.getClass().getSimpleName(), exception);
            return "";
        }
    }

    /**
     * Deserialises JSON into {@code targetClass}.
     *
     * @param json        the JSON
     * @param targetClass the target class
     * @param <T>         the target type
     * @return the deserialised object
     */
    public static <T> T fromJson(final String json, final Class<T> targetClass) {
        return MAPPER.readValue(json, targetClass);
    }

    /**
     * Deserialises JSON into the referenced type.
     *
     * @param json    the JSON
     * @param typeRef the target type reference
     * @param <T>     the target type
     * @return the deserialised object
     */
    public static <T> T fromJson(final String json, final TypeReference<T> typeRef) {
        return MAPPER.readValue(json, typeRef);
    }
}
