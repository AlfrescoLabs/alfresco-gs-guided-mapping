package dev.guidedmapping.ai;

import dev.guidedmapping.core.ai.AiReason;
import java.util.List;
import tools.jackson.databind.JsonNode;

/**
 * The answer of one AI call. The operations are the raw JSON the model wrote (after the redaction is
 * reversed), so the operation validator can check them against the schema.
 */
public record AiResult(boolean available, AiReason reason, String reply, List<JsonNode> operations, boolean trimmed) {

    public AiResult {
        operations = operations == null ? List.of() : List.copyOf(operations);
    }

    public static AiResult unavailable(AiReason reason) {
        return new AiResult(false, reason, null, List.of(), false);
    }
}
