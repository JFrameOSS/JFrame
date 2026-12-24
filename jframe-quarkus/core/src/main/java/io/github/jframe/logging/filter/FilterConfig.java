package io.github.jframe.logging.filter;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/**
 * HTTP filter toggles, bound to {@code jframe.logging.filters.<filter-name>.enabled}.
 *
 * <p>On by default: {@code request-duration}, {@code request-response}, {@code user-identity}.
 * Off by default: {@code transaction-id}, {@code request-id}, {@code outbound-correlation}, {@code outbound-logging}.
 */
@ConfigMapping(prefix = "jframe.logging.filters")
public interface FilterConfig {

    /** TransactionId filter settings. */
    TransactionIdConfig transactionId();

    /** RequestId filter settings. */
    RequestIdConfig requestId();

    /** RequestDuration filter settings. */
    RequestDurationConfig requestDuration();

    /** RequestResponse filter settings. */
    RequestResponseConfig requestResponse();

    /** OutboundCorrelation filter settings. */
    OutboundCorrelationConfig outboundCorrelation();

    /** OutboundLogging filter settings. */
    OutboundLoggingConfig outboundLogging();

    /** UserIdentity filter settings. */
    UserIdentityConfig userIdentity();

    /** Configuration for the {@code TransactionIdFilter}. */
    @SuppressWarnings("PMD.ImplicitFunctionalInterface")
    interface TransactionIdConfig {

        /** Defaults to {@code false}. */
        @WithDefault("false")
        boolean enabled();
    }


    /** Configuration for the {@code RequestIdFilter}. */
    @SuppressWarnings("PMD.ImplicitFunctionalInterface")
    interface RequestIdConfig {

        /** Defaults to {@code false}. */
        @WithDefault("false")
        boolean enabled();
    }


    /** Configuration for the {@code RequestDurationFilter}. */
    @SuppressWarnings("PMD.ImplicitFunctionalInterface")
    interface RequestDurationConfig {

        /** Defaults to {@code true}. */
        @WithDefault("true")
        boolean enabled();
    }


    /** Configuration for the {@code RequestResponseLogFilter}. */
    @SuppressWarnings("PMD.ImplicitFunctionalInterface")
    interface RequestResponseConfig {

        /** Defaults to {@code true}. */
        @WithDefault("true")
        boolean enabled();
    }


    /** Configuration for the {@code OutboundCorrelationFilter}. */
    @SuppressWarnings("PMD.ImplicitFunctionalInterface")
    interface OutboundCorrelationConfig {

        /** Defaults to {@code false}. */
        @WithDefault("false")
        boolean enabled();
    }


    /** Configuration for the {@code OutboundLoggingFilter}. */
    @SuppressWarnings("PMD.ImplicitFunctionalInterface")
    interface OutboundLoggingConfig {

        /** Defaults to {@code false}. */
        @WithDefault("false")
        boolean enabled();
    }


    /** Configuration for the {@code UserIdentityFilter}. */
    @SuppressWarnings("PMD.ImplicitFunctionalInterface")
    interface UserIdentityConfig {

        /** Defaults to {@code true}. */
        @WithDefault("true")
        boolean enabled();
    }
}
