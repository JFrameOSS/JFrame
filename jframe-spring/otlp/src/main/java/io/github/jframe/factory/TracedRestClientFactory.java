package io.github.jframe.factory;

import io.github.jframe.autoconfigure.properties.ApplicationProperties;
import io.github.jframe.security.OutboundAddressGuard;
import io.github.jframe.tracing.HttpFilter;
import lombok.RequiredArgsConstructor;

import java.time.Duration;
import java.util.Objects;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Creates {@link RestClient} builders that trace calls and identify the application. */
@RequiredArgsConstructor
public class TracedRestClientFactory {

    private final ObjectProvider<RestClient.Builder> restClientBuilders;
    private final HttpFilter httpFilter;
    private final HttpClientSSLFactory sslFactory;
    private final ApplicationProperties applicationProperties;

    /**
     * Creates a traced builder that verifies certificates against the default trust store.
     *
     * @param serviceName    name of the called service, used in traces
     * @param connectTimeout connect timeout, must be positive
     * @param readTimeout    read timeout, must be positive
     * @return an independent builder
     */
    public RestClient.Builder builder(final String serviceName, final Duration connectTimeout, final Duration readTimeout) {
        return builder(serviceName, connectTimeout, readTimeout, TlsOptions.defaultTrustStore());
    }

    /**
     * Creates a traced builder with explicit TLS trust.
     *
     * @param serviceName    name of the called service, used in traces
     * @param connectTimeout connect timeout, must be positive
     * @param readTimeout    read timeout, must be positive
     * @param tlsOptions     TLS trust configuration
     * @return an independent builder
     */
    public RestClient.Builder builder(
        final String serviceName,
        final Duration connectTimeout,
        final Duration readTimeout,
        final TlsOptions tlsOptions) {

        requireValid(serviceName, connectTimeout, readTimeout, tlsOptions);
        return builder(serviceName, sslFactory.createRequestFactory(tlsOptions, connectTimeout, readTimeout));
    }

    /**
     * Creates a traced builder that only connects to addresses accepted by the guard. Proxied calls are not protected.
     *
     * @param serviceName    name of the called service, used in traces
     * @param connectTimeout connect timeout, must be positive
     * @param readTimeout    read timeout, must be positive
     * @param tlsOptions     TLS trust configuration
     * @param guard          verifies the addresses of every new connection; replacing the request factory is refused
     * @return an independent builder whose {@code requestFactory(...)} throws {@link IllegalStateException}
     */
    public RestClient.Builder builder(
        final String serviceName,
        final Duration connectTimeout,
        final Duration readTimeout,
        final TlsOptions tlsOptions,
        final OutboundAddressGuard guard) {

        requireValid(serviceName, connectTimeout, readTimeout, tlsOptions);
        Objects.requireNonNull(guard, "guard must not be null");
        return AddressGuardPreserver.preserve(
            builder(serviceName, sslFactory.createRequestFactory(tlsOptions, connectTimeout, readTimeout, guard))
        );
    }

    private RestClient.Builder builder(final String serviceName, final ClientHttpRequestFactory requestFactory) {
        return restClientBuilders.getIfAvailable(RestClient::builder)
            .clone()
            .requestFactory(requestFactory)
            .defaultHeader(HttpHeaders.USER_AGENT, applicationProperties.getName() + "/" + applicationProperties.getVersion())
            .requestInterceptor(httpFilter.getRequestInterceptor(serviceName));
    }

    private static void requireValid(
        final String serviceName,
        final Duration connectTimeout,
        final Duration readTimeout,
        final TlsOptions tlsOptions) {

        Objects.requireNonNull(serviceName, "serviceName must not be null");
        if (serviceName.isBlank()) {
            throw new IllegalArgumentException("serviceName must not be blank");
        }
        requirePositive(connectTimeout, "connectTimeout");
        requirePositive(readTimeout, "readTimeout");
        Objects.requireNonNull(tlsOptions, "tlsOptions must not be null");
    }

    private static void requirePositive(final Duration timeout, final String name) {
        Objects.requireNonNull(timeout, name + " must not be null");
        if (!timeout.isPositive()) {
            throw new IllegalArgumentException(name + " must be positive, but was " + timeout);
        }
    }
}
