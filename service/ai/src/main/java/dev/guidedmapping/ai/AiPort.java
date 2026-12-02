package dev.guidedmapping.ai;

import java.util.List;

/** The AI provider: suggestions for the schema, and chat about the mappings. */
public interface AiPort {

    AiResult suggest(AiContext context);

    AiResult chat(AiContext context, String message, List<ChatTurn> history);
}
