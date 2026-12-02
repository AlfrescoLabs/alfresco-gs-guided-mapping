package dev.guidedmapping.ai;

import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.core.model.WorkingMapping;
import dev.guidedmapping.core.targets.TargetType;
import java.util.List;
import java.util.Map;

/** What the AI sees: the schema with its counts, the target types, the current mappings and their open flags. */
public record AiContext(
        RepositorySchema schema,
        Counts counts,
        List<TargetType> targets,
        List<WorkingMapping> mappings,
        List<FlagInfo> flags,
        boolean redactNames) {

    public AiContext {
        targets = List.copyOf(targets);
        mappings = List.copyOf(mappings);
        flags = flags == null ? List.of() : List.copyOf(flags);
    }

    public record Counts(int locations, int types, int properties, int labels) {}

    /** A flag of the last check, so the AI can explain it; {@code text} is the message the user sees. */
    public record FlagInfo(String mappingId, String code, String textKey, Map<String, String> params, String text) {}
}
