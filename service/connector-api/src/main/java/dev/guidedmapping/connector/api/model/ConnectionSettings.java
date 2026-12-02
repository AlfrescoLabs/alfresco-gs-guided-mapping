package dev.guidedmapping.connector.api.model;

import dev.guidedmapping.connector.api.ConnectorSession;
import dev.guidedmapping.connector.api.RepositoryHttp;
import java.net.URI;
import java.time.Duration;
import java.util.List;

/** Everything a connector needs to talk to one repository. */
public record ConnectionSettings(
        URI baseUrl,
        String username,
        char[] password,
        RepositoryHttp http,
        SchemaLimits limits,
        List<String> excludedNamespaces,
        List<String> locationRoots,
        Duration requestTimeout,
        Duration facetBatchTimeout,
        int facetBatchSize,
        int sampleExtraTries,
        int sampleOffsetLimit,
        ConnectorSession session) {

    public ConnectionSettings {
        excludedNamespaces = List.copyOf(excludedNamespaces);
        locationRoots = List.copyOf(locationRoots);
    }

    @Override
    public String toString() {
        return "ConnectionSettings[baseUrl=" + baseUrl + ", username=" + username + "]";
    }
}
