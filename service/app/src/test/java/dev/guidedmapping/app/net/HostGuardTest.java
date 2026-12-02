package dev.guidedmapping.app.net;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetAddress;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class HostGuardTest {

    private final HostGuard anyHost = new HostGuard(List.of());

    @ParameterizedTest
    @ValueSource(strings = {"169.254.169.254", "::ffff:169.254.169.254", "fe80::1", "fd00:ec2::254", "100.100.100.200"})
    void blockedAddresses(String address) throws Exception {
        assertThat(anyHost.addressAllowed(InetAddress.getByName(address))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"127.0.0.1", "10.0.0.5", "192.168.1.20", "8.8.8.8"})
    void allowedAddresses(String address) throws Exception {
        assertThat(anyHost.addressAllowed(InetAddress.getByName(address))).isTrue();
    }

    @Test
    void emptyAllowlistAllowsAnyHost() {
        assertThat(anyHost.hostAllowed("alfresco.acme.com")).isTrue();
    }

    @Test
    void exactAndWildcardAllowlist() {
        HostGuard guard = new HostGuard(List.of("alfresco", "*.acme.com"));
        assertThat(guard.hostAllowed("alfresco")).isTrue();
        assertThat(guard.hostAllowed("ALFRESCO")).isTrue();
        assertThat(guard.hostAllowed("repo.acme.com")).isTrue();
        assertThat(guard.hostAllowed("acme.com.evil")).isFalse();
        assertThat(guard.hostAllowed("other")).isFalse();
    }

    @Test
    void resolverRejectsBlockedHostsAndAddresses() {
        HostGuard guard = new HostGuard(List.of("allowed.test"));
        GuardedDnsResolver resolver = new GuardedDnsResolver(guard, new org.apache.hc.client5.http.DnsResolver() {
            @Override
            public InetAddress[] resolve(String host) throws java.net.UnknownHostException {
                return new InetAddress[] {InetAddress.getByName("169.254.169.254")};
            }

            @Override
            public String resolveCanonicalHostname(String host) {
                return host;
            }
        });
        assertThatThrownBy(() -> resolver.resolve("other.test")).isInstanceOf(HostNotAllowedException.class);
        assertThatThrownBy(() -> resolver.resolve("allowed.test")).isInstanceOf(HostNotAllowedException.class);
    }
}
