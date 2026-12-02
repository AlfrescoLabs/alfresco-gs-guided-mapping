package dev.guidedmapping.connector.alfresco.testing;

import dev.guidedmapping.connector.api.HttpRequestSpec;
import dev.guidedmapping.connector.api.HttpResult;
import java.time.Duration;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Small JSON helpers over the Alfresco REST API for test setup and checks. */
public class AlfrescoRest {

    public static final String API = "/alfresco/api/-default-/public/alfresco/versions/1";
    public static final String SEARCH = "/alfresco/api/-default-/public/search/versions/1/search";
    public static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final Duration TIMEOUT = Duration.ofSeconds(60);

    private final JdkRepositoryHttp http;

    public AlfrescoRest(JdkRepositoryHttp http) {
        this.http = http;
    }

    public JdkRepositoryHttp http() {
        return http;
    }

    public HttpResult getRaw(String path, Map<String, String> query) {
        return http.send(HttpRequestSpec.get(path, query), TIMEOUT);
    }

    public JsonNode get(String path, Map<String, String> query) {
        return ok(getRaw(path, query), "GET " + path);
    }

    public HttpResult postRaw(String path, Object body) {
        return http.send(HttpRequestSpec.post(path, MAPPER.writeValueAsString(body)), TIMEOUT);
    }

    public JsonNode post(String path, Object body) {
        return ok(postRaw(path, body), "POST " + path);
    }

    public JsonNode put(String path, Object body) {
        HttpRequestSpec spec =
                new HttpRequestSpec(HttpRequestSpec.Method.PUT, path, Map.of(), MAPPER.writeValueAsString(body));
        return ok(http.send(spec, TIMEOUT), "PUT " + path);
    }

    /** Runs an AFTS query and returns the response. */
    public JsonNode search(String query, int maxItems) {
        ObjectNode body = MAPPER.createObjectNode();
        body.putObject("query").put("query", query).put("language", "afts");
        body.putObject("paging").put("maxItems", maxItems).put("skipCount", 0);
        return post(SEARCH, body);
    }

    public long count(String query) {
        return search(query, 1)
                .path("list")
                .path("pagination")
                .path("totalItems")
                .asLong(-1);
    }

    static JsonNode ok(HttpResult result, String what) {
        if (!result.isSuccess()) {
            throw new IllegalStateException(what + " returned " + result.status() + ": " + result.bodyText());
        }
        return result.body().length == 0 ? MAPPER.createObjectNode() : MAPPER.readTree(result.body());
    }

    public static ObjectNode json() {
        return MAPPER.createObjectNode();
    }
}
