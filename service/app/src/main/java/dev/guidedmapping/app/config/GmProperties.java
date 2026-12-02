package dev.guidedmapping.app.config;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** All {@code gm.*} settings. Defaults and environment variables are in application.yml. */
@ConfigurationProperties("gm")
public record GmProperties(
        String targetsFile,
        String namingTableFile,
        Security security,
        Repository repository,
        Schema schema,
        Alfresco alfresco,
        Check check,
        Ai ai) {

    public record Security(List<String> allowedHosts, List<String> allowedRepositoryHosts) {
        public Security {
            allowedHosts = clean(allowedHosts);
            allowedRepositoryHosts = clean(allowedRepositoryHosts);
        }
    }

    public record Repository(
            Duration timeout,
            Duration connectTimeout,
            Duration facetBatchTimeout,
            int facetBatchSize,
            int maxConcurrent,
            int retries,
            List<Duration> backoff) {
        public Repository {
            backoff = backoff == null ? List.of() : List.copyOf(backoff);
        }
    }

    public record Schema(
            int pageSize,
            int maxFolders,
            int maxFolderDepth,
            int maxTags,
            int maxCategoryNodes,
            int maxCategoryDepth) {}

    public record Alfresco(List<String> locationRoots, List<String> excludedNamespaces) {
        public Alfresco {
            locationRoots = clean(locationRoots);
            excludedNamespaces = clean(excludedNamespaces);
        }
    }

    public record Check(
            int sampleSize,
            int sampleCooldownSeconds,
            int sampleExtraTries,
            int sampleOffsetLimit,
            double f3MinShare,
            int f3MinMatches,
            boolean secondaryChildrenNote) {}

    public record Ai(
            String baseUrl,
            String model,
            String apiKey,
            int contextTokens,
            int inputTokens,
            int outputTokens,
            Duration timeout,
            boolean redactNames,
            String providerLabel) {}

    private static List<String> clean(List<String> values) {
        if (values == null) {
            return List.of();
        }
        return values.stream()
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .toList();
    }
}
