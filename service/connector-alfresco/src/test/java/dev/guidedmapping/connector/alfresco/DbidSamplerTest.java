package dev.guidedmapping.connector.alfresco;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.badRequest;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static dev.guidedmapping.connector.alfresco.StubSettings.list;
import static dev.guidedmapping.connector.alfresco.StubSettings.listWithTotal;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.client.MappingBuilder;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import dev.guidedmapping.connector.api.model.Sample;
import dev.guidedmapping.connector.api.model.SampleItem;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

class DbidSamplerTest {

    @RegisterExtension
    static WireMockExtension server = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    private static final long SEED = 42;
    private static final long TOTAL = 10;
    private static final long MAX_DBID = 1000;
    /** {@code MAX_DBID / TOTAL}. */
    private static final long WIDTH = 100;
    /** The highest range start: the last range ends at {@code MAX_DBID}. */
    private static final long UPPER = MAX_DBID - WIDTH + 1;

    private static final Pattern RANGE = Pattern.compile("sys:node-dbid:\\[(\\d+) TO (\\d+)]");

    private static MappingBuilder search() {
        return post(urlPathEqualTo(AlfrescoApi.SEARCH));
    }

    /**
     * Total {@link #TOTAL}; the highest DBID only by the stats facet (the sort method fails); every DBID
     * range is empty unless a test stubs it.
     */
    @BeforeEach
    void repository() {
        stubTotal(TOTAL);
        server.stubFor(search().withRequestBody(matchingJsonPath("$.sort[0].ascending", equalTo("false")))
                .willReturn(badRequest()));
        server.stubFor(search().withRequestBody(matchingJsonPath("$.stats")).willReturn(okJson("""
                        {"list": {
                          "pagination": {"count": 0, "hasMoreItems": false, "totalItems": 10, "skipCount": 0, "maxItems": 1},
                          "entries": [],
                          "context": {"facets": [{
                            "type": "stats", "label": "dbid",
                            "buckets": [{"label": "dbid", "metrics": [
                              {"type": "min", "value": {"min": 3.0}},
                              {"type": "max", "value": {"max": 1000.0}},
                              {"type": "count", "value": {"count": 10}}
                            ]}]
                          }]}
                        }}
                        """)));
        server.stubFor(search().withRequestBody(matchingJsonPath("$.query.query", containing("sys:node-dbid:[")))
                .willReturn(okJson(list())));
    }

    private static void stubTotal(long total) {
        server.stubFor(search().withRequestBody(matchingJsonPath("$.paging.maxItems", equalTo("0")))
                .willReturn(okJson(listWithTotal(total))));
    }

    /** The range starts that the sampler draws with {@link #SEED}. */
    private static long[] starts(int count) {
        SplittableRandom random = new SplittableRandom(SEED);
        long[] starts = new long[count];
        for (int i = 0; i < count; i++) {
            starts[i] = 1 + random.nextLong(UPPER);
        }
        assertThat(LongStream.of(starts).distinct().count()).isEqualTo(count);
        return starts;
    }

    private static void stubRange(long start, String body) {
        String query = DocumentFilter.and("sys:node-dbid:[" + start + " TO " + (start + WIDTH - 1) + "]");
        server.stubFor(search().withRequestBody(matchingJsonPath("$.query.query", equalTo(query)))
                .willReturn(okJson(body)));
    }

    private static String document(String id) {
        return """
                {"id": "%s", "name": "%s.pdf", "nodeType": "cm:content", "path": {"name": "/Company Home/Shared"},
                 "aspectNames": ["cm:titled"], "properties": {"cm:title": "Title %s"}}
                """.formatted(id, id, id);
    }

    private static Sample sample(int size) {
        return new DbidSampler(new AlfrescoApi(StubSettings.of(server)), List.of())
                .sample(size, new SplittableRandom(SEED));
    }

    private static List<JsonNode> searchBodies() {
        List<JsonNode> bodies = new ArrayList<>();
        server.findAll(postRequestedFor(urlPathEqualTo(AlfrescoApi.SEARCH)))
                .forEach(request -> bodies.add(AlfrescoApi.MAPPER.readTree(request.getBodyAsString())));
        return bodies;
    }

    private static List<long[]> rangesRequested() {
        List<long[]> ranges = new ArrayList<>();
        for (JsonNode body : searchBodies()) {
            Matcher matcher = RANGE.matcher(body.path("query").path("query").asText());
            if (matcher.find()) {
                ranges.add(new long[] {Long.parseLong(matcher.group(1)), Long.parseLong(matcher.group(2))});
            }
        }
        return ranges;
    }

    @Test
    void rangesHaveTheWidthOfMaxDbidByTotal() {
        long[] starts = starts(3);
        for (int i = 0; i < 3; i++) {
            stubRange(starts[i], listWithTotal(1, document("n" + i)));
        }

        Sample sample = sample(3);

        assertThat(sample.method()).isEqualTo(Sample.Method.DBID);
        assertThat(sample.total()).isEqualTo(TOTAL);
        List<long[]> ranges = rangesRequested();
        assertThat(ranges).hasSize(3);
        assertThat(ranges).allSatisfy(range -> {
            assertThat(range[1] - range[0] + 1).isEqualTo(WIDTH);
            assertThat(range[0]).isBetween(1L, UPPER);
        });
        assertThat(ranges).extracting(range -> range[0]).containsExactlyInAnyOrder(starts[0], starts[1], starts[2]);
        // Every search is sorted by DBID, and a range search asks for one document with its details.
        assertThat(searchBodies())
                .allSatisfy(body -> assertThat(
                                body.path("sort").path(0).path("field").asText())
                        .isEqualTo("DBID"));
        assertThat(searchBodies())
                .filteredOn(body ->
                        RANGE.matcher(body.path("query").path("query").asText()).find())
                .allSatisfy(body -> {
                    assertThat(body.path("paging").path("maxItems").asInt()).isEqualTo(1);
                    assertThat(body.path("include").toString()).contains("properties", "path", "aspectNames");
                });
    }

    @Test
    void weightIsTheNumberOfDocumentsInTheRange() {
        long[] starts = starts(3);
        stubRange(starts[0], listWithTotal(7, document("n1")));
        stubRange(starts[1], listWithTotal(3, document("n2")));
        stubRange(starts[2], listWithTotal(12, document("n3")));

        Sample sample = sample(3);

        assertThat(sample.items()).extracting(SampleItem::nodeId).containsExactly("n1", "n2", "n3");
        assertThat(sample.items()).extracting(SampleItem::weight).containsExactly(7L, 3L, 12L);
        assertThat(sample.items().get(0).primaryPath()).isEqualTo("/Shared/n1.pdf");
    }

    @Test
    void emptyRangeIsReplacedByAnotherTry() {
        long[] starts = starts(4);
        stubRange(starts[1], listWithTotal(2, document("n2")));
        stubRange(starts[2], listWithTotal(2, document("n3")));
        stubRange(starts[3], listWithTotal(2, document("n4")));

        Sample sample = sample(3);

        assertThat(sample.items()).extracting(SampleItem::nodeId).containsExactly("n2", "n3", "n4");
        assertThat(rangesRequested()).hasSize(4);
    }

    @Test
    void duplicateIsReplacedByAnotherTry() {
        long[] starts = starts(4);
        stubRange(starts[0], listWithTotal(2, document("n1")));
        stubRange(starts[1], listWithTotal(2, document("n1")));
        stubRange(starts[2], listWithTotal(2, document("n3")));
        stubRange(starts[3], listWithTotal(2, document("n4")));

        Sample sample = sample(3);

        assertThat(sample.items()).extracting(SampleItem::nodeId).containsExactly("n1", "n3", "n4");
        assertThat(rangesRequested()).hasSize(4);
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 500})
    void rangeErrorGivesOffsetFallbackWithWeightOne(int status) {
        server.stubFor(search().withRequestBody(matchingJsonPath("$.query.query", containing("sys:node-dbid:[")))
                .willReturn(aResponse().withStatus(status)));
        for (int skip = 0; skip < TOTAL; skip++) {
            server.stubFor(search().withRequestBody(matchingJsonPath("$.query.query", equalTo(DocumentFilter.QUERY)))
                    .withRequestBody(matchingJsonPath("$.paging.maxItems", equalTo("1")))
                    .withRequestBody(matchingJsonPath("$.paging.skipCount", equalTo(Integer.toString(skip))))
                    .withRequestBody(matchingJsonPath("$.include[?(@ == 'aspectNames')]"))
                    .willReturn(okJson(listWithTotal(TOTAL, document("o" + skip)))));
        }

        Sample sample = sample(3);

        assertThat(sample.method()).isEqualTo(Sample.Method.OFFSET);
        assertThat(sample.total()).isEqualTo(TOTAL);
        assertThat(sample.items()).hasSize(3);
        assertThat(sample.items()).extracting(SampleItem::weight).containsOnly(1L);
        assertThat(sample.items()).extracting(SampleItem::nodeId).allMatch(id -> id.startsWith("o"));
        assertThat(rangesRequested()).isNotEmpty();
    }

    @Test
    void totalZeroGivesAnEmptySample() {
        stubTotal(0);

        Sample sample = sample(3);

        assertThat(sample.items()).isEmpty();
        assertThat(sample.total()).isZero();
        // Only the count-only probe and the total: no DBID or range search.
        assertThat(searchBodies()).hasSize(2);
    }
}
