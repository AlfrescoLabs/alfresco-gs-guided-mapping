package dev.guidedmapping.app.net;

import java.net.UnknownHostException;

/** Thrown from DNS resolution when the guard rejects a host or address. */
public class HostNotAllowedException extends UnknownHostException {

    public HostNotAllowedException(String host) {
        super("Host not allowed: " + host);
    }
}
