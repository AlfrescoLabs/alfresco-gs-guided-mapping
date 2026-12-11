package dev.guidedmapping.ai;

import dev.guidedmapping.core.ai.AiReason;
import java.util.List;

/** The port when no AI is configured: every call answers "not available" with the reason. */
public final class DisabledAiPort implements AiPort {

    private final AiReason reason;

    public DisabledAiPort(AiReason reason) {
        this.reason = reason;
    }

    @Override
    public AiResult suggest(AiContext context) {
        return AiResult.unavailable(reason);
    }

    @Override
    public AiResult chat(AiContext context, String message, List<ChatTurn> history) {
        return AiResult.unavailable(reason);
    }

    @Override
    public AiGroupsResult groups(AiGroupContext context) {
        return AiGroupsResult.unavailable(reason);
    }
}
