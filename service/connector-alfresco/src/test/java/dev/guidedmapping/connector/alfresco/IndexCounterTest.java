package dev.guidedmapping.connector.alfresco;

import static com.github.tomakehurst.wiremock.client.WireMock.badRequest;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.model.ConnectionSettings;
import dev.guidedmapping.connector.api.model.CountResult;
import dev.guidedmapping.connector.api.model.DataType;
import dev.guidedmapping.connector.api.model.NeutralSource;
import dev.guidedmapping.connector.api.model.NeutralSource.Kind;
import dev.guidedmapping.connector.api.model.SchemaLimits;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import tools.jackson.databind.JsonNode;

class IndexCounterTest {

    @RegisterExtension
    static WireMockExtension server = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    private static final NeutralSource CONTRACT = new NeutralSource(Kind.TYPE, "acme:contract", null, null, null, null);
    private static final NeutralSource COUNTRY =
            new NeutralSource(Kind.PROPERTY, "ES", "acme:country", null, DataType.STRING, "false");

    /**
     * Every search answers with a total (so the count-only probe works) and two counts: one as a facet
     * query and one as a facet bucket.
     */
    @BeforeEach
    void counts() {
        server.stubFor(post(urlPathEqualTo(AlfrescoApi.SEARCH)).willReturn(okJson("""
                        {"list": {
                          "pagination": {"count": 0, "hasMoreItems": false, "totalItems": 40, "skipCount": 0, "maxItems": 0},
                          "entries": [],
                          "context": {
                            "facetQueries": [
                              {"label": "type|acme:contract|", "filterQuery": "TYPE:\\"acme:contract\\"", "count": 7},
                              {"label": "type|acme:t30|", "count": 2},
                              {"label": "property|ES|acme:country", "count": 3}
                            ],
                            "facets": [
                              {"type": "query", "label": "q", "buckets": [{"label": "tag|signed|", "count": 4}]}
                            ]
                          }
                        }}
                        """)));
    }

    private static IndexCounter counter() {
        return new IndexCounter(new AlfrescoApi(StubSettings.of(server)));
    }

    /** The bodies of the facet batch searches, without the count-only probe. */
    private static List<JsonNode> facetBatches() {
        List<JsonNode> batches = new ArrayList<>();
        server.findAll(postRequestedFor(urlPathEqualTo(AlfrescoApi.SEARCH))).forEach(request -> {
            JsonNode body = AlfrescoApi.MAPPER.readTree(request.getBodyAsString());
            if (body.has("facetQueries")) {
                batches.add(body);
            }
        });
        return batches;
    }

    @Test
    void thirtySourcesMakeTwoBatches() {
        List<NeutralSource> sources = IntStream.rangeClosed(1, 30)
                .mapToObj(i -> new NeutralSource(Kind.TYPE, "acme:t" + i, null, null, null, null))
                .toList();

        Map<String, CountResult> result = counter().count(sources);

        assertThat(result).hasSize(30);
        assertThat(result.get("type|acme:t30|")).isEqualTo(new CountResult.Exact(2));
        assertThat(result.get("type|acme:t1|")).isEqualTo(new CountResult.Exact(0));
        List<JsonNode> batches = facetBatches();
        assertThat(batches).extracting(body -> body.path("facetQueries").size()).containsExactlyInAnyOrder(25, 5);
        assertThat(batches).allSatisfy(body -> {
            assertThat(body.path("query").path("query").asText()).isEqualTo(DocumentFilter.QUERY);
            assertThat(body.path("paging").path("maxItems").asInt()).isZero();
            assertThat(body.path("sort").path(0).path("field").asText()).isEqualTo("DBID");
        });
    }

    @Test
    void eachSourceKindHasItsQuery() {
        List<NeutralSource> sources = List.of(
                new NeutralSource(Kind.LOCATION, "legal / Contracts", null, "f1", null, null),
                CONTRACT,
                new NeutralSource(Kind.TAG, "signed", null, null, null, null),
                new NeutralSource(Kind.CATEGORY, "HR/Personnel", null, null, null, null),
                COUNTRY,
                new NeutralSource(Kind.PROPERTY, "1E+3", "acme:amount", null, DataType.DECIMAL, "true"),
                new NeutralSource(Kind.PROPERTY, "Acme Ltd", "acme:partner", null, DataType.STRING, "both"));

        Map<String, CountResult> result = counter().count(sources);

        Map<String, String> queries = new LinkedHashMap<>();
        List<JsonNode> batches = facetBatches();
        batches.forEach(body -> body.path("facetQueries")
                .forEach(facet -> queries.put(
                        facet.path("label").asText(), facet.path("query").asText())));
        assertThat(queries)
                .containsOnly(
                        Map.entry("location|legal / Contracts|", "ANCESTOR:\"workspace://SpacesStore/f1\""),
                        Map.entry("type|acme:contract|", "TYPE:\"acme:contract\""),
                        Map.entry("tag|signed|", "TAG:\"signed\""),
                        Map.entry(
                                "category|HR/Personnel|",
                                "PATH:\"/cm:categoryRoot/cm:generalclassifiable/cm:HR/cm:Personnel//member\""),
                        Map.entry("property|ES|acme:country", "=acme:country:\"ES\""),
                        Map.entry("property|1E+3|acme:amount", "=acme:amount:\"1000\""),
                        Map.entry("property|Acme Ltd|acme:partner", "=acme:partner:\"Acme Ltd\""));
        // Property-equals facets go in their own batch.
        assertThat(batches).extracting(body -> body.path("facetQueries").size()).containsExactlyInAnyOrder(4, 3);
        assertThat(result.get("type|acme:contract|")).isEqualTo(new CountResult.Exact(7));
        assertThat(result.get("tag|signed|")).isEqualTo(new CountResult.Exact(4));
        assertThat(result.get("property|ES|acme:country")).isEqualTo(new CountResult.Exact(3));
    }

    @Test
    void tokenisedTextAndLocationWithoutNodeAreNotCounted() {
        NeutralSource tokenised =
                new NeutralSource(Kind.PROPERTY, "Acme", "acme:partner", null, DataType.STRING, "true");
        NeutralSource noNode = new NeutralSource(Kind.LOCATION, "legal / Other", null, null, null, null);

        Map<String, CountResult> result = counter().count(List.of(tokenised, noNode, CONTRACT));

        assertThat(result).containsOnlyKeys("type|acme:contract|");
        assertThat(IndexCounter.query(tokenised)).isNull();
        assertThat(IndexCounter.query(noNode)).isNull();
        assertThat(facetBatches()).hasSize(1);
    }

    @Test
    void batchErrorGivesUnavailable() {
        server.stubFor(post(urlPathEqualTo(AlfrescoApi.SEARCH))
                .withRequestBody(matchingJsonPath("$.facetQueries[0].label", containing("property|")))
                .willReturn(badRequest()));

        Map<String, CountResult> result = counter().count(List.of(CONTRACT, COUNTRY));

        assertThat(result.get("type|acme:contract|")).isEqualTo(new CountResult.Exact(7));
        assertThat(result.get("property|ES|acme:country"))
                .isEqualTo(new CountResult.Unavailable(ErrorCode.UNREACHABLE));
    }

    @Test
    void batchTimeoutGivesUnavailableTimeout() {
        server.stubFor(post(urlPathEqualTo(AlfrescoApi.SEARCH))
                .withRequestBody(matchingJsonPath("$.facetQueries[0].label", containing("property|")))
                .willReturn(okJson("{}").withFixedDelay(2000)));
        ConnectionSettings settings = StubSettings.of(
                server,
                SchemaLimits.defaults(),
                StubSettings.SYSTEM_NAMESPACES,
                List.of(StubSettings.SITES_ROOT),
                Duration.ofMillis(300));

        Map<String, CountResult> result = new IndexCounter(new AlfrescoApi(settings)).count(List.of(CONTRACT, COUNTRY));

        assertThat(result.get("type|acme:contract|")).isEqualTo(new CountResult.Exact(7));
        assertThat(result.get("property|ES|acme:country")).isEqualTo(new CountResult.Unavailable(ErrorCode.TIMEOUT));
    }
}
