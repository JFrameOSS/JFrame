package io.github.jframe.logging.filter.config;

import io.github.jframe.logging.filter.type.RequestDurationFilter;
import io.github.jframe.logging.voter.FilterVoter;
import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static io.github.jframe.autoconfigure.properties.LoggingProperties.CONFIG_PREFIX;
import static io.github.jframe.logging.filter.FilterRegistrator.register;

/**
 * Registers the {@link RequestDurationFilter}.
 *
 * <p>Enabled by default; {@code jframe.logging.filters.request-duration.order} defaults to -600.
 */
@Slf4j
@Configuration
@ConditionalOnProperty(
    prefix = RequestDurationFilterConfiguration.FILTER_PREFIX,
    name = "enabled",
    matchIfMissing = true
)
public class RequestDurationFilterConfiguration {

    /**
     * The configuration properties prefix for request duration filter settings.
     * Value: {@value}
     */
    public static final String FILTER_PREFIX = CONFIG_PREFIX + ".filters.request-duration";

    @Value("${" + FILTER_PREFIX + ".order:-600}")
    private int filterOrder;

    /**
     * Create the {@link RequestDurationFilter} bean.
     *
     * @param voter The filter voter.
     * @return the {@link RequestDurationFilter} bean
     */
    @Bean
    @ConditionalOnProperty(
        prefix = FILTER_PREFIX,
        name = "enabled",
        matchIfMissing = true
    )
    public RequestDurationFilter requestDurationFilter(final FilterVoter voter) {
        log.trace("Configuration: order '{}'.", filterOrder);
        return new RequestDurationFilter(voter);
    }

    /**
     * Register the {@link #requestDurationFilter(FilterVoter)} bean.
     *
     * @param filter the request duration filter
     * @return the {@link #requestDurationFilter(FilterVoter)} bean, wrapped in a {@link FilterRegistrationBean}
     */
    @Bean
    @ConditionalOnProperty(
        prefix = FILTER_PREFIX,
        name = "enabled",
        matchIfMissing = true
    )
    public FilterRegistrationBean<RequestDurationFilter> requestDurationFilterRegistration(final RequestDurationFilter filter) {
        return register(filter, filterOrder);
    }
}
