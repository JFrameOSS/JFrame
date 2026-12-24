package io.github.jframe.factory;

import io.github.support.SelfSignedKeyStore;
import io.github.support.StubAddressResolverProvider;
import io.github.support.UnitTest;

import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.time.Duration;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.boot.ssl.SslBundle;
import org.springframework.boot.ssl.SslStoreBundle;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Tests hostname verification of {@link HttpClientSSLFactory} with a trusted certificate. */
@DisplayName("Factory - Hostname verification")
class HostnameVerificationTest extends UnitTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final String LOOPBACK = "127.0.0.1";
    private static final String CERTIFICATE_HOST = "certified.test";
    private static final String OTHER_HOST = "other.test";
    private static final String BODY = "ok";

    @TempDir
    private Path tempDir;

    private HttpsServer server;
    private SSLContext previousDefault;

    @Override
    @AfterEach
    public void tearDown() {
        if (previousDefault != null) {
            SSLContext.setDefault(previousDefault);
        }
        if (server != null) {
            server.stop(0);
        }
        StubAddressResolverProvider.reset();
        super.tearDown();
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(
        value = TlsOptions.Mode.class,
        names = "TRUST_ALL",
        mode = EnumSource.Mode.EXCLUDE
    )
    @DisplayName("Should reject a trusted certificate for another hostname")
    void shouldRejectTrustedCertificateForOtherHostname(final TlsOptions.Mode mode) throws Exception {
        // Given: A server reachable under two names, with a trusted certificate for one of them
        final SelfSignedKeyStore certificate = SelfSignedKeyStore.generate(tempDir, "dns:" + CERTIFICATE_HOST);
        startServer(certificate);
        StubAddressResolverProvider.stub(CERTIFICATE_HOST, InetAddress.getByName(LOOPBACK));
        StubAddressResolverProvider.stub(OTHER_HOST, InetAddress.getByName(LOOPBACK));
        final RestClient client = RestClient.builder()
            .requestFactory(new HttpClientSSLFactory().createRequestFactory(optionsTrusting(certificate, mode), TIMEOUT, TIMEOUT))
            .build();

        // When: Calling the name the certificate is not for
        final ResourceAccessException exception = assertThrows(ResourceAccessException.class, () -> get(client, OTHER_HOST));

        // Then: The call fails on that hostname
        assertThat(exception.getCause(), is(instanceOf(SSLException.class)));
        assertThat(exception.getCause().getMessage(), allOf(containsString("name"), containsString(OTHER_HOST)));

        // And: The same certificate is accepted for its own hostname
        assertThat(get(client, CERTIFICATE_HOST), is(equalTo(BODY)));
    }

    private TlsOptions optionsTrusting(final SelfSignedKeyStore certificate, final TlsOptions.Mode mode) throws Exception {
        final KeyStore trustStore = certificate.trustStore();
        final SslBundle bundle = SslBundle.of(SslStoreBundle.of(null, null, trustStore));
        return switch (mode) {
            case DEFAULT -> {
                previousDefault = SSLContext.getDefault();
                SSLContext.setDefault(bundle.createSslContext());
                yield TlsOptions.defaultTrustStore();
            }
            case CUSTOM -> {
                final Path path = tempDir.resolve("truststore.p12");
                try (OutputStream output = Files.newOutputStream(path)) {
                    trustStore.store(output, SelfSignedKeyStore.PASSWORD.toCharArray());
                }
                yield TlsOptions.customTrustStore(path.toString(), SelfSignedKeyStore.PASSWORD);
            }
            case SSL_BUNDLE -> TlsOptions.sslBundle(bundle);
            case TRUST_ALL -> TlsOptions.trustAll();
        };
    }

    private void startServer(final SelfSignedKeyStore certificate) throws Exception {
        server = HttpsServer.create(new InetSocketAddress(LOOPBACK, 0), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(certificate.serverContext()));
        server.createContext("/", exchange -> {
            try (exchange) {
                exchange.sendResponseHeaders(200, BODY.length());
                exchange.getResponseBody().write(BODY.getBytes());
            }
        });
        server.start();
    }

    private String get(final RestClient client, final String host) {
        return client.get().uri("https://" + host + ":" + server.getAddress().getPort()).retrieve().body(String.class);
    }
}
