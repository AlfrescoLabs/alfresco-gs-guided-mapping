package dev.guidedmapping.app.net;

import java.net.InetAddress;
import java.net.UnknownHostException;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.SystemDefaultDnsResolver;

/**
 * Resolves host names with the system resolver and checks every address with {@link HostGuard}.
 * HttpClient calls it for every new TCP connection, so a later DNS change is checked too.
 */
public class GuardedDnsResolver implements DnsResolver {

    private final HostGuard guard;
    private final DnsResolver delegate;

    public GuardedDnsResolver(HostGuard guard) {
        this(guard, SystemDefaultDnsResolver.INSTANCE);
    }

    GuardedDnsResolver(HostGuard guard, DnsResolver delegate) {
        this.guard = guard;
        this.delegate = delegate;
    }

    @Override
    public InetAddress[] resolve(String host) throws UnknownHostException {
        if (!guard.hostAllowed(host)) {
            throw new HostNotAllowedException(host);
        }
        InetAddress[] addresses = delegate.resolve(host);
        for (InetAddress address : addresses) {
            if (!guard.addressAllowed(address)) {
                throw new HostNotAllowedException(host);
            }
        }
        return addresses;
    }

    @Override
    public String resolveCanonicalHostname(String host) throws UnknownHostException {
        return delegate.resolveCanonicalHostname(host);
    }
}
