package io.github.jframe.logging.filter.config;

import io.github.jframe.logging.filter.type.RequestIdFilter;
import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static io.github.jframe.autoconfigure.properties.LoggingProperties.CONFIG_PREFIX;
import static io.github.jframe.logging.filter.FilterRegistrator.register;
import static io.github.jframe.util.constants.Constants.Headers.REQ_ID_HEADER;

/**
 * Registers the {@link RequestIdFilter}.
 *
 * <p>Opt-in debugging aid (default disabled); {@code jframe.logging.filters.request-id.order} defaults to -900.
 */
@Slf4j
@Configuration
@ConditionalOnProperty(
    prefix = RequestIdFilterConfiguration.FILTER_PREFIX,
    name = "enabled",
    matchIfMissing = false
)
public class RequestIdFilterConfiguration {

    /**
     * The configuration properties prefix for request ID filter settings.
     * Value: {@value}
     */
    public static final String FILTER_PREFIX = CONFIG_PREFIX + ".filters.request-id";

    @Value("${" + FILTER_PREFIX + ".order:-900}")
    private int filterOrder;

    /**
     * Create the {@link RequestIdFilter} bean.
     *
     * @return the {@link RequestIdFilter} bean
     */
    @Bean
    @ConditionalOnProperty(
        prefix = FILTER_PREFIX,
        name = "enabled",
        matchIfMissing = false
    )
    public RequestIdFilter requestIdFilter() {
        log.trace("Configuration: header '{}', order '{}'.", REQ_ID_HEADER, filterOrder);
        return new RequestIdFilter(REQ_ID_HEADER);
    }

    /**
     * Register the {@link RequestIdFilter} bean.
     *
     * @param filter the {@link RequestIdFilter} bean.
     * @return the {@link #requestIdFilter()} bean, wrapped in a {@link FilterRegistrationBean}
     */
    @Bean
    @ConditionalOnProperty(
        prefix = FILTER_PREFIX,
        name = "enabled",
        matchIfMissing = false
    )
    public FilterRegistrationBean<RequestIdFilter> requestIdFilterRegistration(final RequestIdFilter filter) {
        return register(filter, filterOrder);
    }
}
