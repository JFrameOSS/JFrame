package io.github.jframe.logging.filter.config;

import io.github.jframe.logging.filter.type.TransactionIdFilter;
import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static io.github.jframe.autoconfigure.properties.LoggingProperties.CONFIG_PREFIX;
import static io.github.jframe.logging.filter.FilterRegistrator.register;
import static io.github.jframe.util.constants.Constants.Headers.TX_ID_HEADER;

/**
 * Registers the {@link TransactionIdFilter}.
 *
 * <p>Opt-in debugging aid (default disabled); {@code jframe.logging.filters.transaction-id.order} defaults to -800.
 */
@Slf4j
@Configuration
@ConditionalOnProperty(
    prefix = TransactionIdFilterConfiguration.FILTER_PREFIX,
    name = "enabled",
    matchIfMissing = false
)
public class TransactionIdFilterConfiguration {

    /**
     * The configuration properties prefix for transaction ID filter settings.
     * Value: {@value}
     */
    public static final String FILTER_PREFIX = CONFIG_PREFIX + ".filters.transaction-id";

    @Value("${" + FILTER_PREFIX + ".order:-800}")
    private int filterOrder;

    /**
     * Create the {@link TransactionIdFilter} bean.
     *
     * @return the {@link TransactionIdFilter} bean
     */
    @Bean
    @ConditionalOnProperty(
        prefix = FILTER_PREFIX,
        name = "enabled",
        matchIfMissing = false
    )
    public TransactionIdFilter transactionIdFilter() {
        log.trace("Configuration: header '{}', order '{}'.", TX_ID_HEADER, filterOrder);
        return new TransactionIdFilter(TX_ID_HEADER);
    }

    /**
     * Register the {@link #transactionIdFilter()} bean.
     *
     * @param filter the transaction id filter
     * @return the {@link #transactionIdFilter()} bean, wrapped in a {@link FilterRegistrationBean}
     */
    @Bean
    @ConditionalOnProperty(
        prefix = FILTER_PREFIX,
        name = "enabled",
        matchIfMissing = false
    )
    public FilterRegistrationBean<TransactionIdFilter> transactionIdFilterRegistration(final TransactionIdFilter filter) {
        return register(filter, filterOrder);
    }
}
