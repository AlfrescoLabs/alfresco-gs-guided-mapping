package dev.guidedmapping.connector.api;

import java.util.Map;

/** One HTTP request to a repository. The path is relative to the connection's base URL. */
public record HttpRequestSpec(Method method, String path, Map<String, String> query, String jsonBody) {

    public enum Method {
        GET,
        POST,
        PUT
    }

    public HttpRequestSpec {
        query = query == null ? Map.of() : Map.copyOf(query);
    }

    public static HttpRequestSpec get(String path, Map<String, String> query) {
        return new HttpRequestSpec(Method.GET, path, query, null);
    }

    public static HttpRequestSpec post(String path, String jsonBody) {
        return new HttpRequestSpec(Method.POST, path, Map.of(), jsonBody);
    }
}
