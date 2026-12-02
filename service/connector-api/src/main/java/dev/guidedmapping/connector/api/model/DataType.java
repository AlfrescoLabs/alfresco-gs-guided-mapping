package dev.guidedmapping.connector.api.model;

import com.fasterxml.jackson.annotation.JsonValue;

/** Data types of the tool. */
public enum DataType {
    STRING("string"),
    INTEGER("integer"),
    DECIMAL("decimal"),
    BOOLEAN("boolean"),
    DATE("date"),
    DATETIME("datetime");

    private final String json;

    DataType(String json) {
        this.json = json;
    }

    @JsonValue
    public String json() {
        return json;
    }

    public static DataType fromJson(String value) {
        for (DataType type : values()) {
            if (type.json.equals(value)) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unknown data type: " + value);
    }
}
