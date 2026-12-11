package dev.guidedmapping.ai;

import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.core.model.Group;
import java.util.List;

/** What the AI sees for the groups call: the schema with its counts and all current groups. */
public record AiGroupContext(
        RepositorySchema schema, AiContext.Counts counts, List<Group> groups, boolean redactNames) {

    public AiGroupContext {
        groups = groups == null ? List.of() : List.copyOf(groups);
    }
}
