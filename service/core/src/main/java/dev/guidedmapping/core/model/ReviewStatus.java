package dev.guidedmapping.core.model;

import com.fasterxml.jackson.annotation.JsonValue;

public enum ReviewStatus {
    SUGGESTED("suggested"),
    ACCEPTED("accepted");

    private final String json;

    ReviewStatus(String json) {
        this.json = json;
    }

    @JsonValue
    public String json() {
        return json;
    }
}
