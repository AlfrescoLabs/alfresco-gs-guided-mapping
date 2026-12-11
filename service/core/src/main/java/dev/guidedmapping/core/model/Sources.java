package dev.guidedmapping.core.model;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** Helpers for source JSON written by the AI. */
public final class Sources {

    private Sources() {}

    /** The neutral {@code signal} follows from the native {@code type}; the model may leave it out. */
    public static void addSignal(JsonNode source) {
        if (source instanceof ObjectNode object && !object.has("signal")) {
            String signal = switch (object.path("type").asString("")) {
                case "folder" -> "location";
                case "contentType" -> "type";
                case "tag", "category" -> "label";
                case "property" -> "property";
                default -> null;
            };
            if (signal != null) {
                object.put("signal", signal);
            }
        }
    }
}
