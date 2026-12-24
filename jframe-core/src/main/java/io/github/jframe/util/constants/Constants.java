package io.github.jframe.util.constants;

import lombok.experimental.UtilityClass;

import java.time.ZoneId;

/**
 * Container class for application constants organized by category.
 */
public final class Constants {

    private Constants() {
        // Private constructor to prevent instantiation
    }

    /**
     * Constants for HTTP headers.
     */
    @UtilityClass
    public static class Headers {

        public static final String TX_ID_HEADER = "x-transaction-id";
        public static final String REQ_ID_HEADER = "x-request-id";
        public static final String L7_REQUEST_ID = "X-Layer7-Requestid";
        public static final String X_RATELIMIT_LIMIT = "X-RateLimit-Limit";
        public static final String X_RATELIMIT_REMAINING = "X-RateLimit-Remaining";
        public static final String X_RATELIMIT_RESET = "X-RateLimit-Reset";
    }


    /**
     * Constants for protocols.
     */
    @UtilityClass
    public static class Protocols {

        public static final String TLS = "TLS";
    }


    /**
     * Character constants which are used in various contexts.
     */
    @UtilityClass
    public static class Characters {

        public static final String SYSTEM_NEW_LINE = System.lineSeparator();
        public static final Character EQUAL = '=';
        public static final Character AMPERSAND = '&';
        public static final Character QUOTE = '"';
        public static final Character LT = '<';
        public static final Character NEW_LINE = '\n';
        public static final Character CARRIAGE_RETURN = '\r';
        public static final Character JSON_ESCAPE = '\\';
        public static final Character COLON = ':';
        public static final Character PERCENTAGE = '%';
    }


    /**
     * Constants used in date time.
     */
    @UtilityClass
    public static class DateTime {

        public static final ZoneId EUROPE_AMSTERDAM = ZoneId.of("Europe/Amsterdam");
    }
}
