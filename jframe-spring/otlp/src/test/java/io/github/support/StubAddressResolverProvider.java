package io.github.support;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.net.spi.InetAddressResolver;
import java.net.spi.InetAddressResolverProvider;
import java.security.Security;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;

/** Answers and records lookups of stubbed host names; other names use the JDK resolver. Registered JVM-wide. */
public class StubAddressResolverProvider extends InetAddressResolverProvider {

    private static final Map<String, List<InetAddress>> ANSWERS = new ConcurrentHashMap<>();
    private static final Map<String, List<InetAddress>> FIRST_ANSWERS = new ConcurrentHashMap<>();
    private static final List<String> LOOKUPS = new CopyOnWriteArrayList<>();

    /** Makes {@code host} resolve to the given addresses. */
    public static void stub(final String host, final InetAddress... addresses) {
        ANSWERS.put(host, List.of(addresses));
    }

    /** Makes {@code host} resolve to {@code first} once and to {@code later} afterwards. */
    public static void stubChanging(final String host, final InetAddress first, final InetAddress later) {
        stub(host, later);
        FIRST_ANSWERS.put(host, List.of(first));
    }

    /** Returns the stubbed host names looked up so far, in order. */
    public static List<String> lookups() {
        return List.copyOf(LOOKUPS);
    }

    /** Removes all stubs and recorded lookups. */
    public static void reset() {
        ANSWERS.clear();
        FIRST_ANSWERS.clear();
        LOOKUPS.clear();
    }

    /** Disables the JDK address cache, which would otherwise hide repeated lookups. */
    @Override
    public InetAddressResolver get(final Configuration configuration) {
        Security.setProperty("networkaddress.cache.ttl", "0");
        final InetAddressResolver jdkResolver = configuration.builtinResolver();
        return new InetAddressResolver() {

            @Override
            public Stream<InetAddress> lookupByName(final String host, final LookupPolicy policy) throws UnknownHostException {
                final List<InetAddress> answer = ANSWERS.get(host);
                if (answer == null) {
                    return jdkResolver.lookupByName(host, policy);
                }
                LOOKUPS.add(host);
                final List<InetAddress> firstAnswer = FIRST_ANSWERS.remove(host);
                return (firstAnswer == null ? answer : firstAnswer).stream();
            }

            @Override
            public String lookupByAddress(final byte[] address) throws UnknownHostException {
                return jdkResolver.lookupByAddress(address);
            }
        };
    }

    @Override
    public String name() {
        return "stub";
    }
}
