package dev.guidedmapping.ai;

import dev.guidedmapping.core.ai.AiReason;
import java.util.List;
import tools.jackson.databind.JsonNode;

/**
 * The answer of one groups call. The groups are the raw JSON the model wrote, with the real names restored,
 * so the group validator can check them against the schema.
 */
public record AiGroupsResult(boolean available, AiReason reason, List<JsonNode> groups, boolean trimmed) {

    public AiGroupsResult {
        groups = groups == null ? List.of() : List.copyOf(groups);
    }

    public static AiGroupsResult unavailable(AiReason reason) {
        return new AiGroupsResult(false, reason, List.of(), false);
    }
}
