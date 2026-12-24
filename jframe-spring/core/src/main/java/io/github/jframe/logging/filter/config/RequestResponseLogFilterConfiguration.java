package io.github.jframe.logging.filter.config;

import io.github.jframe.autoconfigure.properties.LoggingProperties;
import io.github.jframe.logging.filter.type.RequestResponseLogFilter;
import io.github.jframe.logging.logger.RequestResponseLogger;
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
 * Registers the {@link RequestResponseLogFilter}.
 *
 * <p>Enabled by default; {@code jframe.logging.filters.request-response.order} defaults to -700.
 */
@Slf4j
@Configuration
@ConditionalOnProperty(
    prefix = RequestResponseLogFilterConfiguration.FILTER_PREFIX,
    name = "enabled",
    matchIfMissing = true
)
public class RequestResponseLogFilterConfiguration {

    /**
     * The configuration properties prefix for request/response log filter settings.
     * Value: {@value}
     */
    public static final String FILTER_PREFIX = CONFIG_PREFIX + ".filters.request-response";

    @Value("${" + FILTER_PREFIX + ".order:-700}")
    private int filterOrder;

    /**
     * Create the request/response logging filter bean.
     *
     * @param voter             The filter voter.
     * @param logger            The logger.
     * @param loggingProperties The logging configuration properties.
     * @return the {@link RequestResponseLogFilter} bean
     */
    @Bean
    @ConditionalOnProperty(
        prefix = FILTER_PREFIX,
        name = "enabled",
        matchIfMissing = true
    )
    public RequestResponseLogFilter requestResponseLogFilter(final FilterVoter voter, final RequestResponseLogger logger,
        final LoggingProperties loggingProperties) {
        log.trace("Configuration: order '{}'.", filterOrder);
        return new RequestResponseLogFilter(logger, voter, loggingProperties);
    }

    /**
     * Create and register the {@link RequestResponseLogFilter} bean.
     *
     * @param filter The filter to register.
     * @return the requestResponseLogFilter bean, wrapped in a {@link FilterRegistrationBean}
     */
    @Bean
    @ConditionalOnProperty(
        prefix = FILTER_PREFIX,
        name = "enabled",
        matchIfMissing = true
    )
    public FilterRegistrationBean<RequestResponseLogFilter> requestResponseLogFilterRegistration(final RequestResponseLogFilter filter) {
        return register(filter, filterOrder);
    }
}
