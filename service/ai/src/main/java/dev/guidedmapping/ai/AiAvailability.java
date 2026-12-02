package dev.guidedmapping.ai;

import dev.guidedmapping.core.ai.AiReason;

/** Whether the AI can be used now. Reasons in this order: not configured, budget exceeded, unreachable. */
public class AiAvailability {

    private final AiSettings settings;
    private final AiStartupCheck startupCheck;
    private final AiHealth health;

    public AiAvailability(AiSettings settings, AiStartupCheck startupCheck, AiHealth health) {
        this.settings = settings;
        this.startupCheck = startupCheck;
        this.health = health;
    }

    /** The reason the AI is not available, or null when it is. */
    public AiReason reason() {
        if (!settings.configured()) {
            return AiReason.NOT_CONFIGURED;
        }
        if (!startupCheck.withinBudget()) {
            return AiReason.BUDGET_EXCEEDED;
        }
        if (!health.reachable()) {
            return AiReason.UNREACHABLE;
        }
        return null;
    }

    public boolean available() {
        return reason() == null;
    }

    public String provider() {
        return settings.configured() ? settings.providerLabel() : "";
    }

    public String model() {
        return settings.configured() ? settings.model() : "";
    }
}
