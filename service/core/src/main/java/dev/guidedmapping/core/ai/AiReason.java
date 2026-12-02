package dev.guidedmapping.core.ai;

import com.fasterxml.jackson.annotation.JsonValue;

/** Why the AI helper is not available or gave no result. */
public enum AiReason {
    NOT_CONFIGURED("not-configured"),
    UNREACHABLE("unreachable"),
    TIMEOUT("timeout"),
    BUDGET_EXCEEDED("budget-exceeded"),
    SCHEMA_TOO_LARGE("schema-too-large"),
    INVALID_OUTPUT("invalid-output");

    private final String value;

    AiReason(String value) {
        this.value = value;
    }

    @JsonValue
    public String value() {
        return value;
    }
}
