package dev.guidedmapping.connector.api.model;

import java.util.List;
import java.util.Map;

/** One sampled document. {@code tags} holds tag names; {@code weight} is the size of its DBID range. */
public record SampleItem(
        String nodeId,
        String name,
        String primaryPath,
        String type,
        List<String> aspects,
        List<String> tags,
        List<String> categoryIds,
        Map<String, Object> properties,
        long weight) {

    public SampleItem {
        aspects = List.copyOf(aspects);
        tags = List.copyOf(tags);
        categoryIds = List.copyOf(categoryIds);
        // Property values from JSON can be null, which Map.copyOf does not allow.
        properties = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(properties));
    }
}
