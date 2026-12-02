package dev.guidedmapping.ai;

import dev.guidedmapping.core.model.WorkingMapping;
import dev.guidedmapping.core.targets.TargetTypes;
import dev.guidedmapping.core.targets.TargetTypesLoader;
import dev.guidedmapping.core.testing.FixtureSchemas;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.List;

final class AiTestData {

    private AiTestData() {}

    static TargetTypes targets() {
        try (var input = new FileInputStream("../../config/targets.yml")) {
            return TargetTypesLoader.load(input, "targets.yml");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static AiContext context(boolean redact) {
        return context(redact, List.of());
    }

    static AiContext context(boolean redact, List<WorkingMapping> mappings) {
        return new AiContext(
                FixtureSchemas.seed(),
                new AiContext.Counts(5, 2, 15, 4),
                targets().all(),
                mappings,
                List.of(new AiContext.FlagInfo(
                        "m-1",
                        "F1",
                        "flag.F1.estimate",
                        java.util.Map.of(),
                        "The sample found no items for this source.")),
                redact);
    }

    static AiSettings settings(String baseUrl, Duration timeout) {
        return new AiSettings(baseUrl, "ai/gpt-oss", "", 16384, 8000, 4000, timeout, false, "Docker Model Runner");
    }
}
