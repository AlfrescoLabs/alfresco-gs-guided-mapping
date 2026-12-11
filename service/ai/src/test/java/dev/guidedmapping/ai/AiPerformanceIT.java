package dev.guidedmapping.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.guidedmapping.core.model.WorkingMapping;
import dev.guidedmapping.core.suggest.RuleSuggester;
import dev.guidedmapping.core.testing.FixtureSchemas;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Measures "suggest" with the default model on the seed schema, after the rule suggestions, against the local Docker Model Runner
 * (target: 90 s). Runs only with {@code -Dai.performance=true}; skipped when the model server is down.
 */
@EnabledIfSystemProperty(named = "ai.performance", matches = "true")
class AiPerformanceIT {

    private static final String BASE = System.getProperty("ai.base-url", "http://localhost:12434/engines/v1");
    private static final String MODEL = System.getProperty("ai.model", "ai/gpt-oss");

    @Test
    void suggestWithinTarget() throws Exception {
        assumeTrue(reachable(), "model server not reachable at " + BASE);
        AiSettings settings = new AiSettings(
                BASE, MODEL, "", 16384, 8000, 4000, Duration.ofSeconds(180), false, "Docker Model Runner");
        AiPort port = AiConfig.createPort(settings, new AiStartupCheck(settings));
        Instant start = Instant.now();
        // As in step 2: the rule suggestions exist before the AI is asked.
        List<WorkingMapping> current =
                new RuleSuggester().suggest(FixtureSchemas.seed(), AiTestData.tickedGroups(), "cm:created");
        AiResult result = port.suggest(AiTestData.context(false, current));
        Duration took = Duration.between(start, Instant.now());
        System.out.printf(
                "AI suggest with %s: %d s, available=%s, reason=%s, operations=%d, reply=%s%n",
                MODEL,
                took.toSeconds(),
                result.available(),
                result.reason(),
                result.operations().size(),
                result.reply());
        result.operations().forEach(operation -> System.out.println("  " + operation));
        assertThat(result.available()).isTrue();
        assertThat(took).isLessThan(Duration.ofSeconds(90));
        Set<String> mapped =
                current.stream().map(WorkingMapping::targetContentType).collect(Collectors.toSet());
        assertThat(result.operations())
                .as("no added mapping for a target that already has one")
                .noneMatch(operation -> operation.path("op").asString("").equals("add")
                        && mapped.contains(operation
                                .path("mapping")
                                .path("targetContentType")
                                .asString("")));
    }

    private static boolean reachable() {
        try {
            HttpResponse<Void> response = HttpClient.newHttpClient()
                    .send(
                            HttpRequest.newBuilder(URI.create(BASE + "/models"))
                                    .timeout(Duration.ofSeconds(5))
                                    .build(),
                            HttpResponse.BodyHandlers.discarding());
            return response.statusCode() == 200;
        } catch (Exception e) {
            return false;
        }
    }
}
