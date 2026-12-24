package io.github.jframe.security;

import java.math.BigInteger;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Refuses hosts that resolve to internal or reserved addresses, unless their range is explicitly allowed.
 */
public final class OutboundAddressGuard {

    /** Everything outside {@code 2000::/3} is refused: it holds no public IPv6 addresses. */
    private static final List<Range> REFUSED = parseAll(
        "0.0.0.0/8",
        "10.0.0.0/8",
        "100.64.0.0/10",
        "127.0.0.0/8",
        "168.63.129.16/32",
        "169.254.0.0/16",
        "172.16.0.0/12",
        "192.0.0.0/24",
        "192.0.2.0/24",
        "192.88.99.0/24",
        "192.168.0.0/16",
        "198.18.0.0/15",
        "198.51.100.0/24",
        "203.0.113.0/24",
        "224.0.0.0/3",
        "::/3",
        "2001::/23",
        "2001:db8::/32",
        "3fff::/20",
        "4000::/2",
        "8000::/1"
    );

    /** The unspecified and loopback addresses, which would otherwise look IPv4-compatible. */
    private static final Range NATIVE = Range.parse("::/127");
    private static final Range COMPATIBLE = Range.parse("::/96");
    private static final Range NAT64 = Range.parse("64:ff9b::/96");
    private static final Range SIX_TO_FOUR = Range.parse("2002::/16");
    private static final Range TEREDO = Range.parse("2001::/32");

    private final List<Range> allowed;

    private OutboundAddressGuard(final List<Range> allowed) {
        this.allowed = allowed;
    }

    /**
     * Creates a guard.
     *
     * @param allowedRanges internal ranges to accept, in CIDR notation
     * @throws IllegalArgumentException if a range is invalid
     */
    public static OutboundAddressGuard create(final String... allowedRanges) {
        return new OutboundAddressGuard(parseAll(allowedRanges));
    }

    /**
     * Verifies that every address of a host may be connected to.
     *
     * @throws OutboundAddressRefusedException if any address is refused, or there are none
     */
    public void verify(final String host, final InetAddress... addresses) throws UnknownHostException {
        if (addresses == null || addresses.length == 0) {
            throw new OutboundAddressRefusedException(host);
        }
        for (final InetAddress address : addresses) {
            if (address == null || isRefused(effectiveAddress(address))) {
                throw new OutboundAddressRefusedException(host);
            }
        }
    }

    private boolean isRefused(final byte[] address) {
        return contains(REFUSED, address) && !contains(allowed, address);
    }

    private static boolean contains(final List<Range> ranges, final byte[] address) {
        return ranges.stream().anyMatch(range -> range.contains(address));
    }

    /** Returns the embedded IPv4 address if there is one; {@code getByAddress} itself unwraps the mapped form. */
    private static byte[] effectiveAddress(final InetAddress address) throws UnknownHostException {
        final byte[] bytes = InetAddress.getByAddress(address.getAddress()).getAddress();
        final byte[] effective;
        if (NATIVE.contains(bytes)) {
            effective = bytes;
        } else if (COMPATIBLE.contains(bytes) || NAT64.contains(bytes)) {
            effective = Arrays.copyOfRange(bytes, 12, 16);
        } else if (SIX_TO_FOUR.contains(bytes)) {
            effective = Arrays.copyOfRange(bytes, 2, 6);
        } else if (TEREDO.contains(bytes)) {
            effective = Arrays.copyOfRange(bytes, 12, 16);
            for (int i = 0; i < effective.length; i++) {
                effective[i] = (byte) ~effective[i];
            }
        } else {
            effective = bytes;
        }
        return effective;
    }

    private static List<Range> parseAll(final String... ranges) {
        return Stream.of(ranges).map(Range::parse).toList();
    }

    /** An IPv4 or IPv6 range in CIDR notation. */
    private static final class Range {

        private static final String OCTET = "(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)";

        /** Admits only literals that {@link InetAddress#getByName} parses or rejects without a DNS lookup. */
        private static final Pattern CIDR = Pattern.compile(
            "(" + OCTET + "(?:\\." + OCTET + "){3}|[0-9a-fA-F]*:[0-9a-fA-F:.]*)/(\\d{1,3})"
        );

        private final int length;
        private final int hostBits;
        private final BigInteger network;

        private Range(final byte[] address, final int prefix) {
            this.length = address.length;
            this.hostBits = address.length * Byte.SIZE - prefix;
            this.network = new BigInteger(1, address);
        }

        private static Range parse(final String text) {
            final Matcher matcher = CIDR.matcher(String.valueOf(text));
            if (!matcher.matches()) {
                throw invalid(text, null);
            }
            final String literal = matcher.group(1);
            try {
                final Range range = new Range(InetAddress.getByName(literal).getAddress(), Integer.parseInt(matcher.group(2)));
                final boolean mapped = literal.contains(":") && range.length == 4;
                if (mapped || range.hostBits < 0 || !range.masked(range.network).equals(range.network)) {
                    throw invalid(text, null);
                }
                return range;
            } catch (final UnknownHostException exception) {
                throw invalid(text, exception);
            }
        }

        private static IllegalArgumentException invalid(final String text, final Throwable cause) {
            return new IllegalArgumentException("Invalid address range: " + text, cause);
        }

        private boolean contains(final byte[] address) {
            return address.length == length && masked(new BigInteger(1, address)).equals(network);
        }

        private BigInteger masked(final BigInteger address) {
            return address.shiftRight(hostBits).shiftLeft(hostBits);
        }
    }
}
