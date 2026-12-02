package dev.guidedmapping.connector.alfresco;

import dev.guidedmapping.connector.api.HttpRequestSpec;
import dev.guidedmapping.connector.api.HttpResult;
import dev.guidedmapping.connector.api.model.ConnectionSettings;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** The Alfresco REST calls the connector uses. All go through the connection's transport. */
public final class AlfrescoApi {

    public static final String API = "/alfresco/api/-default-/public/alfresco/versions/1";
    public static final String SEARCH = "/alfresco/api/-default-/public/search/versions/1/search";
    public static final String DISCOVERY = "/alfresco/api/discovery";
    static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final ConnectionSettings settings;

    public AlfrescoApi(ConnectionSettings settings) {
        this.settings = settings;
    }

    public ConnectionSettings settings() {
        return settings;
    }

    public HttpResult getRaw(String path, Map<String, String> query) {
        return settings.http().send(HttpRequestSpec.get(path, query), settings.requestTimeout());
    }

    /** GET returning JSON; any non-2xx status throws. */
    public JsonNode get(String path, Map<String, String> query) {
        return MAPPER.readTree(
                StatusMapper.requireSuccess(getRaw(path, query), "GET " + path).body());
    }

    /** A paged list call with {@code maxItems} = page size and the given skip. */
    public JsonNode page(String path, Map<String, String> query, int skip) {
        Map<String, String> paged = new LinkedHashMap<>(query);
        paged.put("maxItems", Integer.toString(settings.limits().pageSize()));
        paged.put("skipCount", Integer.toString(skip));
        return get(path, paged);
    }

    public HttpResult searchRaw(ObjectNode body, Duration timeout) {
        return settings.http().send(HttpRequestSpec.post(SEARCH, MAPPER.writeValueAsString(body)), timeout);
    }

    /** Search returning JSON; any non-2xx status throws. */
    public JsonNode search(ObjectNode body) {
        return MAPPER.readTree(StatusMapper.requireSuccess(searchRaw(body, settings.requestTimeout()), "search")
                .body());
    }

    /**
     * A search body for an AFTS query. It is sorted by DBID: without a Solr-only part, Alfresco may answer a
     * simple query from the database, which gives other totals than the index counts. The sort also makes
     * paging stable.
     */
    public static ObjectNode query(String afts, int maxItems, int skip) {
        ObjectNode body = MAPPER.createObjectNode();
        body.putObject("query").put("query", afts).put("language", "afts");
        body.putObject("paging").put("maxItems", maxItems).put("skipCount", skip);
        body.putArray("sort")
                .addObject()
                .put("type", "FIELD")
                .put("field", "DBID")
                .put("ascending", true);
        return body;
    }

    public static JsonNode entries(JsonNode list) {
        return list.path("list").path("entries");
    }

    public static boolean hasMore(JsonNode list) {
        return list.path("list").path("pagination").path("hasMoreItems").asBoolean(false);
    }

    public static long totalItems(JsonNode list) {
        return list.path("list").path("pagination").path("totalItems").asLong(0);
    }
}
