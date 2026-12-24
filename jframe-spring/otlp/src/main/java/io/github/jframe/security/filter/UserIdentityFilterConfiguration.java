package io.github.jframe.security.filter;

import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static io.github.jframe.autoconfigure.properties.LoggingProperties.CONFIG_PREFIX;
import static io.github.jframe.logging.filter.FilterRegistrator.register;

/**
 * Registers the {@link UserIdentityFilter}, after authentication so the security context is populated.
 *
 * <p>Enabled by default; {@code jframe.logging.filters.user-identity.order} defaults to 100.
 */
@Slf4j
@Configuration
@ConditionalOnProperty(
    prefix = UserIdentityFilterConfiguration.FILTER_PREFIX,
    name = "enabled",
    matchIfMissing = true
)
public class UserIdentityFilterConfiguration {

    /**
     * The configuration properties prefix for user identity filter settings.
     * Value: {@value}
     */
    public static final String FILTER_PREFIX = CONFIG_PREFIX + ".filters.user-identity";

    @Value("${" + FILTER_PREFIX + ".order:100}")
    private int filterOrder;

    /**
     * Create the {@link UserIdentityFilter} bean.
     *
     * @return the {@link UserIdentityFilter} bean
     */
    @Bean
    @ConditionalOnProperty(
        prefix = FILTER_PREFIX,
        name = "enabled",
        matchIfMissing = true
    )
    public UserIdentityFilter userIdentityFilter() {
        log.trace("Configuration: order '{}'.", filterOrder);
        return new UserIdentityFilter();
    }

    /**
     * Register the {@link UserIdentityFilter} bean.
     *
     * @param filter the {@link UserIdentityFilter} bean.
     * @return the {@link #userIdentityFilter()} bean, wrapped in a {@link FilterRegistrationBean}
     */
    @Bean
    @ConditionalOnProperty(
        prefix = FILTER_PREFIX,
        name = "enabled",
        matchIfMissing = true
    )
    public FilterRegistrationBean<UserIdentityFilter> userIdentityFilterRegistration(
        final UserIdentityFilter filter) {
        return register(filter, filterOrder);
    }
}
