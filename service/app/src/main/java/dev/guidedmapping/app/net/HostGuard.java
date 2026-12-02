package dev.guidedmapping.app.net;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Decides which repository hosts and addresses the server may call. Link-local and cloud metadata
 * addresses are always blocked; the host allowlist applies when it is set.
 */
public class HostGuard {

    private static final Set<String> METADATA_ADDRESSES = Set.of("fd00:ec2:0:0:0:0:0:254", "100.100.100.200");

    private final List<String> allowedHosts;

    public HostGuard(List<String> allowedHosts) {
        this.allowedHosts =
                allowedHosts.stream().map(host -> host.toLowerCase(Locale.ROOT)).toList();
    }

    /** True when the host name is allowed by {@code ALLOWED_REPOSITORY_HOSTS} (empty list allows any host). */
    public boolean hostAllowed(String host) {
        if (allowedHosts.isEmpty()) {
            return true;
        }
        String name = host.toLowerCase(Locale.ROOT);
        for (String allowed : allowedHosts) {
            if (allowed.startsWith("*.")) {
                if (name.endsWith(allowed.substring(1))) {
                    return true;
                }
            } else if (name.equals(allowed)) {
                return true;
            }
        }
        return false;
    }

    /** True when the resolved address may be called. IPv4-mapped IPv6 addresses are checked as IPv4. */
    public boolean addressAllowed(InetAddress address) {
        InetAddress checked = unmapped(address);
        if (checked.isLinkLocalAddress()) {
            return false;
        }
        return !METADATA_ADDRESSES.contains(checked.getHostAddress().toLowerCase(Locale.ROOT));
    }

    private static InetAddress unmapped(InetAddress address) {
        byte[] bytes = address.getAddress();
        if (bytes.length == 16 && isIpv4Mapped(bytes)) {
            try {
                return InetAddress.getByAddress(new byte[] {bytes[12], bytes[13], bytes[14], bytes[15]});
            } catch (UnknownHostException e) {
                return address;
            }
        }
        return address;
    }

    private static boolean isIpv4Mapped(byte[] bytes) {
        for (int i = 0; i < 10; i++) {
            if (bytes[i] != 0) {
                return false;
            }
        }
        return bytes[10] == (byte) 0xff && bytes[11] == (byte) 0xff;
    }
}
