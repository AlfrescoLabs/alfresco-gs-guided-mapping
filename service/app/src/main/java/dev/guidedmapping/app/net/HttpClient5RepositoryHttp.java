package dev.guidedmapping.app.net;

import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.HttpRequestSpec;
import dev.guidedmapping.connector.api.HttpResult;
import dev.guidedmapping.connector.api.RepositoryException;
import dev.guidedmapping.connector.api.RepositoryHttp;
import java.io.Closeable;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.stream.Collectors;
import javax.net.ssl.SSLException;
import org.apache.hc.client5.http.ConnectTimeoutException;
import org.apache.hc.client5.http.HttpRequestRetryStrategy;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.protocol.HttpClientContext;
import org.apache.hc.core5.http.ClassicHttpRequest;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.Header;
import org.apache.hc.core5.http.HttpHeaders;
import org.apache.hc.core5.http.HttpRequest;
import org.apache.hc.core5.http.HttpResponse;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.hc.core5.http.io.support.ClassicRequestBuilder;
import org.apache.hc.core5.http.protocol.HttpContext;
import org.apache.hc.core5.util.TimeValue;
import org.apache.hc.core5.util.Timeout;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Transport for one connection: address check on every new TCP connection, no redirects, Basic
 * authentication, a limit of parallel requests, and retries on HTTP 429 and 503 only.
 */
public class HttpClient5RepositoryHttp implements RepositoryHttp, Closeable {

    private static final Logger LOG = LoggerFactory.getLogger(HttpClient5RepositoryHttp.class);
    private static final Duration MAX_RETRY_AFTER = Duration.ofSeconds(10);

    private final URI baseUrl;
    private final String authorization;
    private final Semaphore permits;
    private final CloseableHttpClient client;

    public HttpClient5RepositoryHttp(
            URI baseUrl,
            String username,
            char[] password,
            HostGuard guard,
            int maxConcurrent,
            Duration connectTimeout,
            int retries,
            List<Duration> backoff) {
        this.baseUrl = baseUrl;
        this.authorization = "Basic "
                + Base64.getEncoder()
                        .encodeToString((username + ":" + new String(password)).getBytes(StandardCharsets.UTF_8));
        this.permits = new Semaphore(maxConcurrent, true);
        this.client = HttpClients.custom()
                .setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
                        .setDnsResolver(new GuardedDnsResolver(guard))
                        .setMaxConnTotal(maxConcurrent)
                        .setMaxConnPerRoute(maxConcurrent)
                        .setDefaultConnectionConfig(ConnectionConfig.custom()
                                .setConnectTimeout(Timeout.of(connectTimeout))
                                .build())
                        .build())
                .disableRedirectHandling()
                .disableCookieManagement()
                .setRetryStrategy(new StatusRetryStrategy(retries, backoff))
                .build();
    }

    @Override
    public HttpResult send(HttpRequestSpec spec, Duration timeout) {
        ClassicHttpRequest request = build(spec);
        HttpClientContext context = HttpClientContext.create();
        context.setRequestConfig(RequestConfig.custom()
                .setResponseTimeout(Timeout.of(timeout))
                .setRedirectsEnabled(false)
                .build());
        try {
            permits.acquire();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RepositoryException(ErrorCode.TIMEOUT, "Interrupted while waiting for a request slot");
        }
        try {
            HttpResult result = client.execute(
                    request,
                    context,
                    response -> new HttpResult(
                            response.getCode(),
                            response.getEntity() == null ? new byte[0] : EntityUtils.toByteArray(response.getEntity()),
                            headers(response.getHeaders())));
            if (result.status() >= 300 && result.status() < 400) {
                throw new RepositoryException(
                        ErrorCode.REDIRECT_BLOCKED, "Redirect " + result.status() + " from " + request.getRequestUri());
            }
            return result;
        } catch (IOException e) {
            throw map(e, request);
        } finally {
            permits.release();
        }
    }

    private ClassicHttpRequest build(HttpRequestSpec spec) {
        URI uri = URI.create(baseUrl.toString() + spec.path() + query(spec.query()));
        ClassicRequestBuilder builder = switch (spec.method()) {
            case GET -> ClassicRequestBuilder.get(uri);
            case POST -> ClassicRequestBuilder.post(uri);
            case PUT -> ClassicRequestBuilder.put(uri);
        };
        builder.addHeader(HttpHeaders.AUTHORIZATION, authorization);
        builder.addHeader(HttpHeaders.ACCEPT, "application/json");
        if (spec.jsonBody() != null) {
            builder.setEntity(new StringEntity(spec.jsonBody(), ContentType.APPLICATION_JSON));
        }
        return builder.build();
    }

    private static String query(Map<String, String> query) {
        if (query.isEmpty()) {
            return "";
        }
        return query.entrySet().stream()
                .map(entry -> encode(entry.getKey()) + "=" + encode(entry.getValue()))
                .collect(Collectors.joining("&", "?", ""));
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static Map<String, String> headers(Header[] headers) {
        Map<String, String> result = new LinkedHashMap<>();
        for (Header header : headers) {
            result.put(header.getName(), header.getValue());
        }
        return result;
    }

    private static RepositoryException map(IOException e, ClassicHttpRequest request) {
        String detail =
                e.getClass().getSimpleName() + " calling " + request.getMethod() + " " + request.getRequestUri();
        LOG.warn("Repository call failed: {}", detail, e);
        if (e instanceof HostNotAllowedException) {
            return new RepositoryException(ErrorCode.HOST_NOT_ALLOWED, detail, e);
        }
        if (e instanceof SSLException) {
            return new RepositoryException(ErrorCode.CERT_UNTRUSTED, detail, e);
        }
        if (e instanceof SocketTimeoutException
                || e instanceof ConnectTimeoutException
                || e instanceof InterruptedIOException) {
            return new RepositoryException(ErrorCode.TIMEOUT, detail, e);
        }
        return new RepositoryException(ErrorCode.UNREACHABLE, detail, e);
    }

    @Override
    public void close() {
        try {
            client.close();
        } catch (IOException e) {
            LOG.debug("Closing the repository client failed", e);
        }
    }

    /** Retries every method on HTTP 429 and 503 only; waits for {@code Retry-After} up to 10 s. */
    static final class StatusRetryStrategy implements HttpRequestRetryStrategy {

        private final int retries;
        private final List<Duration> backoff;

        StatusRetryStrategy(int retries, List<Duration> backoff) {
            this.retries = retries;
            this.backoff = backoff.isEmpty() ? List.of(Duration.ofSeconds(1)) : backoff;
        }

        @Override
        public boolean retryRequest(HttpRequest request, IOException exception, int execCount, HttpContext context) {
            return false;
        }

        @Override
        public boolean retryRequest(HttpResponse response, int execCount, HttpContext context) {
            int code = response.getCode();
            return (code == 429 || code == 503) && execCount <= retries;
        }

        @Override
        public TimeValue getRetryInterval(HttpResponse response, int execCount, HttpContext context) {
            Header retryAfter = response.getFirstHeader(HttpHeaders.RETRY_AFTER);
            if (retryAfter != null) {
                try {
                    Duration wait = Duration.ofSeconds(
                            Long.parseLong(retryAfter.getValue().trim()));
                    return TimeValue.of(wait.compareTo(MAX_RETRY_AFTER) > 0 ? MAX_RETRY_AFTER : wait);
                } catch (NumberFormatException ignored) {
                    // An HTTP date is not supported; the configured backoff is used instead.
                }
            }
            Duration wait = backoff.get(Math.min(execCount - 1, backoff.size() - 1));
            return TimeValue.of(wait);
        }
    }
}
