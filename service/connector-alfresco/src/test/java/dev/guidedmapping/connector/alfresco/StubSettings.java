package dev.guidedmapping.connector.alfresco;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import dev.guidedmapping.connector.alfresco.testing.JdkRepositoryHttp;
import dev.guidedmapping.connector.api.ConnectorSession;
import dev.guidedmapping.connector.api.model.ConnectionSettings;
import dev.guidedmapping.connector.api.model.SchemaLimits;
import java.net.URI;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/** Connection settings and list bodies for unit tests against a WireMock server. */
final class StubSettings {

    static final List<String> SYSTEM_NAMESPACES = List.of("http://www\\.alfresco\\.org/.*");
    static final String SITES_ROOT = "/app:company_home/st:sites/*/cm:documentLibrary";
    static final String SHARED_ROOT = "/app:company_home/app:shared";

    private StubSettings() {}

    static ConnectionSettings of(WireMockExtension server) {
        return of(server, SchemaLimits.defaults(), SYSTEM_NAMESPACES, List.of(SITES_ROOT), Duration.ofSeconds(10));
    }

    static ConnectionSettings of(WireMockExtension server, SchemaLimits limits, List<String> roots) {
        return of(server, limits, SYSTEM_NAMESPACES, roots, Duration.ofSeconds(10));
    }

    static ConnectionSettings of(
            WireMockExtension server,
            SchemaLimits limits,
            List<String> excluded,
            List<String> roots,
            Duration facetBatchTimeout) {
        URI baseUrl = URI.create(server.baseUrl());
        return new ConnectionSettings(
                baseUrl,
                "admin",
                "admin".toCharArray(),
                new JdkRepositoryHttp(baseUrl, "admin", "admin"),
                limits,
                excluded,
                roots,
                Duration.ofSeconds(10),
                facetBatchTimeout,
                25,
                5,
                10000,
                new ConnectorSession());
    }

    /** A one-page REST or Search API list; each argument is the JSON of one {@code entry}. */
    static String list(String... entries) {
        return listWithTotal(entries.length, entries);
    }

    /** A one-page list with the given {@code totalItems}. */
    static String listWithTotal(long totalItems, String... entries) {
        String joined =
                Arrays.stream(entries).map(entry -> "{\"entry\":" + entry + "}").collect(Collectors.joining(","));
        return """
                {"list": {
                  "pagination": {"count": %d, "hasMoreItems": false, "totalItems": %d, "skipCount": 0, "maxItems": 100},
                  "entries": [%s]
                }}
                """.formatted(entries.length, totalItems, joined);
    }
}
