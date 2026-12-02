package dev.guidedmapping.app.net;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import com.sun.net.httpserver.HttpServer;
import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.HttpRequestSpec;
import dev.guidedmapping.connector.api.HttpResult;
import dev.guidedmapping.connector.api.RepositoryException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HttpClient5RepositoryHttpTest {

    private WireMockServer server;
    private HttpClient5RepositoryHttp http;

    @BeforeEach
    void start() {
        server = new WireMockServer(wireMockConfig().dynamicPort());
        server.start();
        http = client(URI.create("http://127.0.0.1:" + server.port()), 4);
    }

    @AfterEach
    void stop() {
        http.close();
        server.stop();
    }

    private static HttpClient5RepositoryHttp client(URI base, int maxConcurrent) {
        return new HttpClient5RepositoryHttp(
                base,
                "admin",
                "admin".toCharArray(),
                new HostGuard(List.of()),
                maxConcurrent,
                Duration.ofSeconds(2),
                2,
                List.of(Duration.ofMillis(10), Duration.ofMillis(20)));
    }

    private static HttpRequestSpec ping() {
        return HttpRequestSpec.get("/ping", Map.of());
    }

    @Test
    void basicAuthIsSent() {
        server.stubFor(get("/ping").willReturn(aResponse().withStatus(200).withBody("ok")));
        HttpResult result = http.send(ping(), Duration.ofSeconds(2));
        assertThat(result.bodyText()).isEqualTo("ok");
        server.verify(getRequestedFor(urlEqualTo("/ping"))
                .withHeader(
                        "Authorization",
                        com.github.tomakehurst.wiremock.client.WireMock.equalTo("Basic YWRtaW46YWRtaW4=")));
    }

    @Test
    void queryParametersAreEncoded() {
        server.stubFor(get(urlPathEqualTo("/search")).willReturn(aResponse().withStatus(200)));
        http.send(HttpRequestSpec.get("/search", Map.of("where", "(tag='a b')")), Duration.ofSeconds(2));
        server.verify(getRequestedFor(urlEqualTo("/search?where=%28tag%3D%27a%20b%27%29")));
    }

    @Test
    void redirectIsBlocked() {
        server.stubFor(
                get("/ping").willReturn(aResponse().withStatus(302).withHeader("Location", "http://169.254.169.254/")));
        assertThatThrownBy(() -> http.send(ping(), Duration.ofSeconds(2)))
                .isInstanceOfSatisfying(
                        RepositoryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.REDIRECT_BLOCKED));
    }

    @Test
    void twoServiceUnavailableAnswersAreRetried() {
        server.stubFor(get("/ping")
                .inScenario("retry")
                .whenScenarioStateIs(Scenario.STARTED)
                .willReturn(aResponse().withStatus(503))
                .willSetStateTo("second"));
        server.stubFor(get("/ping")
                .inScenario("retry")
                .whenScenarioStateIs("second")
                .willReturn(aResponse().withStatus(503))
                .willSetStateTo("third"));
        server.stubFor(get("/ping")
                .inScenario("retry")
                .whenScenarioStateIs("third")
                .willReturn(aResponse().withStatus(200).withBody("ok")));
        assertThat(http.send(ping(), Duration.ofSeconds(2)).status()).isEqualTo(200);
        server.verify(3, getRequestedFor(urlEqualTo("/ping")));
    }

    @Test
    void threeServiceUnavailableAnswersFail() {
        server.stubFor(get("/ping").willReturn(aResponse().withStatus(503)));
        assertThat(http.send(ping(), Duration.ofSeconds(2)).status()).isEqualTo(503);
        server.verify(3, getRequestedFor(urlEqualTo("/ping")));
    }

    @Test
    void otherErrorsAreNotRetried() {
        server.stubFor(get("/ping").willReturn(aResponse().withStatus(500)));
        assertThat(http.send(ping(), Duration.ofSeconds(2)).status()).isEqualTo(500);
        server.verify(1, getRequestedFor(urlEqualTo("/ping")));
    }

    @Test
    void slowAnswerGivesTimeout() {
        server.stubFor(get("/ping").willReturn(aResponse().withStatus(200).withFixedDelay(1500)));
        assertThatThrownBy(() -> http.send(ping(), Duration.ofMillis(300)))
                .isInstanceOfSatisfying(
                        RepositoryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.TIMEOUT));
    }

    @Test
    void closedPortGivesUnreachable() {
        HttpClient5RepositoryHttp closed = client(URI.create("http://127.0.0.1:1"), 4);
        assertThatThrownBy(() -> closed.send(ping(), Duration.ofSeconds(1)))
                .isInstanceOfSatisfying(
                        RepositoryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.UNREACHABLE));
        closed.close();
    }

    @Test
    void blockedAddressGivesHostNotAllowed() {
        HttpClient5RepositoryHttp guarded = new HttpClient5RepositoryHttp(
                URI.create("http://localhost:" + server.port()),
                "a",
                "b".toCharArray(),
                new HostGuard(List.of("alfresco")),
                4,
                Duration.ofSeconds(1),
                0,
                List.of());
        assertThatThrownBy(() -> guarded.send(ping(), Duration.ofSeconds(1)))
                .isInstanceOfSatisfying(
                        RepositoryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.HOST_NOT_ALLOWED));
        guarded.close();
    }

    @Test
    void neverMoreThanFourRequestsInFlight() throws Exception {
        AtomicInteger inFlight = new AtomicInteger();
        AtomicInteger maximum = new AtomicInteger();
        HttpServer slow = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        slow.setExecutor(Executors.newFixedThreadPool(10));
        slow.createContext("/ping", exchange -> {
            maximum.accumulateAndGet(inFlight.incrementAndGet(), Math::max);
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            inFlight.decrementAndGet();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        slow.start();
        HttpClient5RepositoryHttp limited =
                client(URI.create("http://127.0.0.1:" + slow.getAddress().getPort()), 4);
        ExecutorService pool = Executors.newFixedThreadPool(5);
        List<Future<HttpResult>> results = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            results.add(pool.submit(() -> limited.send(ping(), Duration.ofSeconds(5))));
        }
        for (Future<HttpResult> result : results) {
            assertThat(result.get().status()).isEqualTo(200);
        }
        assertThat(maximum.get()).isLessThanOrEqualTo(4);
        pool.shutdown();
        limited.close();
        slow.stop(0);
    }
}
