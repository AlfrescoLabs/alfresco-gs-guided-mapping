package dev.guidedmapping.connector.alfresco.testing;

import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.HttpRequestSpec;
import dev.guidedmapping.connector.api.HttpResult;
import dev.guidedmapping.connector.api.RepositoryException;
import dev.guidedmapping.connector.api.RepositoryHttp;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/** Test-only transport on the JDK HTTP client: Basic authentication, no retries, no address checks. */
public class JdkRepositoryHttp implements RepositoryHttp {

    private final URI baseUrl;
    private final String authorization;
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public JdkRepositoryHttp(URI baseUrl, String username, String password) {
        this.baseUrl = baseUrl;
        this.authorization = "Basic "
                + Base64.getEncoder().encodeToString((username + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    public URI baseUrl() {
        return baseUrl;
    }

    @Override
    public HttpResult send(HttpRequestSpec spec, Duration timeout) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri(spec.path(), spec.query()))
                .timeout(timeout)
                .header("Authorization", authorization)
                .header("Accept", "application/json");
        HttpRequest.BodyPublisher body = spec.jsonBody() == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(spec.jsonBody());
        if (spec.jsonBody() != null) {
            builder.header("Content-Type", "application/json");
        }
        builder.method(spec.method().name(), body);
        return execute(builder.build());
    }

    /** Sends a raw body, for content uploads and CMIS form posts. */
    public HttpResult sendRaw(String method, String path, String contentType, byte[] body, Duration timeout) {
        HttpRequest request = HttpRequest.newBuilder(uri(path, Map.of()))
                .timeout(timeout)
                .header("Authorization", authorization)
                .header("Content-Type", contentType)
                .method(method, HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        return execute(request);
    }

    private HttpResult execute(HttpRequest request) {
        try {
            HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            Map<String, String> headers = new LinkedHashMap<>();
            response.headers().map().forEach((name, values) -> headers.put(name, String.join(",", values)));
            return new HttpResult(response.statusCode(), response.body(), headers);
        } catch (HttpTimeoutException e) {
            throw new RepositoryException(ErrorCode.TIMEOUT, request.uri().toString(), e);
        } catch (IOException e) {
            throw new RepositoryException(ErrorCode.UNREACHABLE, request.uri().toString(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RepositoryException(ErrorCode.TIMEOUT, request.uri().toString(), e);
        }
    }

    private URI uri(String path, Map<String, String> query) {
        String suffix = query.isEmpty()
                ? ""
                : query.entrySet().stream()
                        .map(entry -> encode(entry.getKey()) + "=" + encode(entry.getValue()))
                        .collect(Collectors.joining("&", "?", ""));
        return URI.create(baseUrl + path + suffix);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
