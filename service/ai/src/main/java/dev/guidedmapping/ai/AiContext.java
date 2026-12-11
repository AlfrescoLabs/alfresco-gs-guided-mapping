package dev.guidedmapping.ai;

import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.core.model.Group;
import dev.guidedmapping.core.model.WorkingMapping;
import java.util.List;
import java.util.Map;

/**
 * What the AI sees for suggest and chat: the schema with its counts, the ticked groups, the current
 * mappings and their open flags. {@code set} and {@code runMappingIds} are for suggest only: the groups of
 * the request and the ids of the rule cards of the run.
 */
public record AiContext(
        RepositorySchema schema,
        Counts counts,
        List<Group> groups,
        List<String> set,
        List<String> runMappingIds,
        List<WorkingMapping> mappings,
        List<FlagInfo> flags,
        boolean redactNames) {

    public AiContext {
        groups = groups == null ? List.of() : List.copyOf(groups);
        set = set == null ? List.of() : List.copyOf(set);
        runMappingIds = runMappingIds == null ? List.of() : List.copyOf(runMappingIds);
        mappings = List.copyOf(mappings);
        flags = flags == null ? List.of() : List.copyOf(flags);
    }

    public record Counts(int locations, int types, int properties, int labels) {

        public static Counts of(RepositorySchema schema) {
            return new Counts(
                    schema.locations().size(),
                    schema.types().size(),
                    schema.properties().size(),
                    schema.tags().size() + schema.categories().size());
        }
    }

    /** A flag of the last check, so the AI can explain it; {@code text} is the message the user sees. */
    public record FlagInfo(String mappingId, String code, String textKey, Map<String, String> params, String text) {}
}
