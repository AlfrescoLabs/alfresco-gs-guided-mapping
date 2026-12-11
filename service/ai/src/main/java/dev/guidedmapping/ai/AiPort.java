package dev.guidedmapping.ai;

import java.util.List;

/** The AI provider: proposed groups, suggestions for the schema, and chat about the mappings. */
public interface AiPort {

    AiResult suggest(AiContext context);

    AiResult chat(AiContext context, String message, List<ChatTurn> history);

    /** New groups proposed from the schema names and the current groups. */
    AiGroupsResult groups(AiGroupContext context);
}
