package io.github.jframe.security;

import java.io.Serial;
import java.net.UnknownHostException;

/**
 * Thrown when a host has an address the application may not connect to; never reveals that address.
 */
public class OutboundAddressRefusedException extends UnknownHostException {

    @Serial
    private static final long serialVersionUID = 1L;

    /** Constructs a new {@code OutboundAddressRefusedException} naming the refused host. */
    public OutboundAddressRefusedException(final String host) {
        super("Outbound address refused for host: " + host);
    }
}
