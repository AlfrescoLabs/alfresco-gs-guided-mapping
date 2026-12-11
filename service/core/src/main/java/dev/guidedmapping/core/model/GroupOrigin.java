package dev.guidedmapping.core.model;

import com.fasterxml.jackson.annotation.JsonValue;

/** Where a group comes from: the rules, the AI, or the user. */
public enum GroupOrigin {
    RULES("rules"),
    AI("ai"),
    USER("user");

    private final String json;

    GroupOrigin(String json) {
        this.json = json;
    }

    @JsonValue
    public String json() {
        return json;
    }
}
