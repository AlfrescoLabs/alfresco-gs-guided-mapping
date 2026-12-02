package dev.guidedmapping.ai;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Probes {@code GET <api root>/models} (5 s) at startup and every 60 s. */
public class AiHealth {

    private static final Logger LOG = LoggerFactory.getLogger(AiHealth.class);
    private static final Duration PROBE_TIMEOUT = Duration.ofSeconds(5);

    private final AiSettings settings;
    private final HttpClient http;
    private volatile boolean reachable;

    public AiHealth(AiSettings settings) {
        this.settings = settings;
        this.http = HttpClient.newBuilder().connectTimeout(PROBE_TIMEOUT).build();
    }

    public boolean reachable() {
        return reachable;
    }

    /** Runs the probe; called at startup and then on a fixed delay. */
    public void probe() {
        if (!settings.configured()) {
            reachable = false;
            return;
        }
        boolean before = reachable;
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(settings.apiRoot() + "/models"))
                    .timeout(PROBE_TIMEOUT)
                    .header("Authorization", "Bearer " + settings.effectiveApiKey())
                    .GET()
                    .build();
            HttpResponse<Void> response = http.send(request, HttpResponse.BodyHandlers.discarding());
            reachable = response.statusCode() == 200;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            reachable = false;
        } catch (Exception e) {
            reachable = false;
        }
        if (before != reachable) {
            LOG.info("AI model at {} is {}", settings.apiRoot(), reachable ? "reachable" : "not reachable");
        }
    }
}
