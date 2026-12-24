package io.github.jframe.security;

import io.github.support.UnitTest;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Unit tests for {@link OutboundAddressGuard}. Addresses are literals or raw bytes, so nothing is looked up in DNS.
 */
@DisplayName("Unit Test - Outbound Address Guard")
class OutboundAddressGuardTest extends UnitTest {

    private static final String HOST = "target.example.com";
    private static final String PUBLIC_ADDRESS = "8.8.8.8";
    private static final String MAPPED_PREFIX = "::ffff:";

    @ParameterizedTest
    @ValueSource(
        strings = {
            // Unspecified and "this network"
            "0.0.0.0",
            "0.255.255.255",
            "::",
            // Loopback
            "127.0.0.0",
            "127.0.0.1",
            "127.255.255.255",
            "::1",
            // Private
            "10.0.0.0",
            "10.255.255.255",
            "172.16.0.0",
            "172.31.255.255",
            "192.168.0.0",
            "192.168.255.255",
            "fc00::",
            "fdff:ffff:ffff:ffff:ffff:ffff:ffff:ffff",
            "fec0::1",
            // Carrier-grade NAT
            "100.64.0.0",
            "100.127.255.255",
            // Link-local
            "169.254.0.0",
            "169.254.255.255",
            "fe80::",
            "febf:ffff:ffff:ffff:ffff:ffff:ffff:ffff",
            // Cloud metadata
            "169.254.169.254",
            "192.0.0.192",
            "fd00:ec2::254",
            // Multicast
            "224.0.0.0",
            "239.255.255.255",
            "ff00::",
            "ff02::1",
            // Reserved and broadcast
            "198.18.0.0",
            "198.19.255.255",
            "240.0.0.0",
            "255.255.255.254",
            "255.255.255.255"
        }
    )
    @DisplayName("Should refuse internal address when nothing is allowed")
    void shouldRefuseInternalAddressWhenNothingIsAllowed(final String literal) throws UnknownHostException {
        // Given: A guard without allowed ranges
        final OutboundAddressGuard guard = OutboundAddressGuard.create();

        // When: Verifying an internal address
        final boolean refused = isRefused(guard, literal);

        // Then: The address is refused
        assertThat(refused, is(true));
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
            // Just outside the internal IPv4 ranges
            "1.0.0.0",
            "9.255.255.255",
            "11.0.0.0",
            "100.63.255.255",
            "100.128.0.0",
            "126.255.255.255",
            "128.0.0.0",
            "169.253.255.255",
            "169.255.0.0",
            "172.15.255.255",
            "172.32.0.0",
            "192.167.255.255",
            "192.169.0.0",
            "198.17.255.255",
            "198.20.0.0",
            "223.255.255.255",
            // Ordinary IPv6, including neighbours of Teredo and 6to4
            "2606:4700:4700::1111",
            "2001:4860:4860::8888",
            "2003::1",
            // NAT64 of a public IPv4 address
            "64:ff9b::8.8.8.8"
        }
    )
    @DisplayName("Should accept public address when nothing is allowed")
    void shouldAcceptPublicAddressWhenNothingIsAllowed(final String literal) throws UnknownHostException {
        // Given: A guard without allowed ranges
        final OutboundAddressGuard guard = OutboundAddressGuard.create();

        // When: Verifying a public address
        final boolean refused = isRefused(guard, literal);

        // Then: The address is accepted
        assertThat(refused, is(false));
    }

    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource(
        {
            "mapped,     ::ffff:10.0.0.1",
            "mapped,     ::ffff:169.254.169.254",
            "compatible, ::10.0.0.1",
            "compatible, ::169.254.169.254",
            "NAT64,      64:ff9b::10.0.0.1",
            "NAT64,      64:ff9b::169.254.169.254",
            "6to4,       2002:a00:1::1",
            "6to4,       2002:a9fe:a9fe::1",
            "Teredo,     2001:0:4136:e378:8000:63bf:f5ff:fffe",
            "Teredo,     2001:0:4136:e378:8000:63bf:5601:5601"
        }
    )
    @DisplayName("Should judge IPv6 address by its embedded IPv4 address")
    void shouldFollowEmbeddedIpv4AddressWhenAddressIsIpv6(final String form, final String literal) throws UnknownHostException {
        // Given: One guard that allows nothing and one that allows the embedded IPv4 addresses
        final OutboundAddressGuard strict = OutboundAddressGuard.create();
        final OutboundAddressGuard allowing = OutboundAddressGuard.create("10.0.0.0/8", "169.254.169.254/32");

        // When: Verifying the same address with both
        final boolean refusedByStrict = isRefused(strict, literal);
        final boolean refusedByAllowing = isRefused(allowing, literal);

        // Then: Only the guard that allows the IPv4 address accepts it
        assertThat(form, refusedByStrict, is(true));
        assertThat(form, refusedByAllowing, is(false));
    }

    @ParameterizedTest(name = "{0} accepts {1} to {2}, refuses {3} and {4}")
    @CsvSource(
        {
            "10.1.0.0/16,    10.1.0.0,    10.1.255.255,                            10.0.255.255,      10.2.0.0",
            "172.20.0.0/14,  172.20.0.0,  172.23.255.255,                          172.19.255.255,    172.24.0.0",
            "127.0.0.1/32,   127.0.0.1,   127.0.0.1,                               127.0.0.0,         127.0.0.2",
            "fd00:8000::/17, fd00:8000::, fd00:ffff:ffff:ffff:ffff:ffff:ffff:ffff, fd00:7fff:ffff::1, fd01::",
            "::1/128,        ::1,         ::1,                                     ::,                127.0.0.1",
            "0.0.0.0/0,      10.0.0.1,    255.255.255.255,                         ::1,               fd00::1"
        }
    )
    @DisplayName("Should accept only addresses inside the range when a range is allowed")
    void shouldAcceptOnlyAddressesInsideRangeWhenRangeIsAllowed(
        final String range,
        final String first,
        final String last,
        final String below,
        final String above) throws UnknownHostException {
        // Given: A guard that allows a single range
        final OutboundAddressGuard guard = OutboundAddressGuard.create(range);

        // When: Verifying addresses inside and outside the range
        final boolean insideRefused = isRefused(guard, first) || isRefused(guard, last);
        final boolean outsideRefused = isRefused(guard, below) && isRefused(guard, above);

        // Then: Only the addresses inside the range are accepted
        assertThat(insideRefused, is(false));
        assertThat(outsideRefused, is(true));
    }

    @ParameterizedTest
    @CsvSource(
        {
            "8.8.8.8,  1.1.1.1,  false",
            "10.0.0.1, 8.8.8.8,  true",
            "8.8.8.8,  10.0.0.1, true"
        }
    )
    @DisplayName("Should refuse host when any of its addresses is refused")
    void shouldRefuseHostWhenAnyAddressIsRefused(final String first, final String second, final boolean expected)
        throws UnknownHostException {
        // Given: A guard without allowed ranges
        final OutboundAddressGuard guard = OutboundAddressGuard.create();

        // When: Verifying a host that resolves to two addresses
        final boolean refused = isRefused(guard, first, second);

        // Then: One internal address is enough to refuse the host
        assertThat(refused, is(expected));
    }

    @Test
    @DisplayName("Should refuse host when it has no addresses")
    void shouldRefuseHostWhenItHasNoAddresses() throws UnknownHostException {
        // Given: A guard without allowed ranges
        final OutboundAddressGuard guard = OutboundAddressGuard.create();

        // When: Verifying a host without addresses
        final boolean refused = isRefused(guard);

        // Then: The host is refused
        assertThat(refused, is(true));
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
            "10.1.2.3",
            "fd00::1"
        }
    )
    @DisplayName("Should name the host but not the address when refusing")
    void shouldNameHostButNotAddressWhenRefusing(final String literal) throws UnknownHostException {
        // Given: A host that resolves to a public and an internal address
        final OutboundAddressGuard guard = OutboundAddressGuard.create();
        final InetAddress internal = anAddress(literal);
        final InetAddress external = anAddress(PUBLIC_ADDRESS);

        // When: Verifying the host
        final UnknownHostException exception = assertThrows(
            OutboundAddressRefusedException.class,
            () -> guard.verify(HOST, external, internal)
        );

        // Then: The message does not reveal what the host resolved to
        assertThat(exception.getMessage(), containsString(HOST));
        assertThat(exception.getMessage(), not(containsString(internal.getHostAddress())));
        assertThat(exception.getMessage(), not(containsString(literal)));
    }

    /**
     * {@code localhost/32} and {@code /32} would become 127.0.0.1/32 if the range were resolved instead of parsed.
     */
    @ParameterizedTest
    @NullSource
    @ValueSource(
        strings = {
            "",
            "   ",
            "10.0.0.0",
            "fd00::",
            "10.0.0.0/",
            "10.0.0.0/33",
            "fd00::/129",
            "10.0.0.0/-1",
            "10.0.0.0/eight",
            "localhost/32",
            "/32",
            "10.1.2.3/8",
            "172.24.0.0/12",
            "fd00::1/8"
        }
    )
    @DisplayName("Should fail at creation when an allowed range is invalid")
    void shouldFailAtCreationWhenAllowedRangeIsInvalid(final String range) {
        // Given: A valid range followed by an invalid one
        final String[] ranges = {
            "192.168.0.0/16",
            range
        };

        // When: Creating the guard
        final IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> OutboundAddressGuard.create(ranges)
        );

        // Then: The message names the invalid range
        assertThat(exception.getMessage(), containsString(String.valueOf(range)));
    }

    private static boolean isRefused(final OutboundAddressGuard guard, final String... literals) throws UnknownHostException {
        final InetAddress[] addresses = new InetAddress[literals.length];
        for (int i = 0; i < literals.length; i++) {
            addresses[i] = anAddress(literals[i]);
        }
        try {
            guard.verify(HOST, addresses);
            return false;
        } catch (final OutboundAddressRefusedException exception) {
            return true;
        }
    }

    /**
     * Parses a literal, keeping IPv4-mapped addresses as IPv6 where Java would return an IPv4 address.
     */
    private static InetAddress anAddress(final String literal) throws UnknownHostException {
        if (!literal.startsWith(MAPPED_PREFIX)) {
            return InetAddress.getByName(literal);
        }
        final byte[] ipv4 = InetAddress.getByName(literal.substring(MAPPED_PREFIX.length())).getAddress();
        final byte[] mapped = new byte[16];
        Arrays.fill(mapped, 10, 12, (byte) 0xff);
        System.arraycopy(ipv4, 0, mapped, 12, ipv4.length);
        return Inet6Address.getByAddress(null, mapped, -1);
    }
}
