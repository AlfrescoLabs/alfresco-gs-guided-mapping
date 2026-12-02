package dev.guidedmapping.core.ai;

import dev.guidedmapping.core.model.PropertyRow;
import dev.guidedmapping.core.model.Source;
import java.util.List;

/** A mapping in an AI operation: no accepted flags, no review status, and no row 0 (the browser adds it). */
public record AiMapping(String id, String targetContentType, Source source, List<PropertyRow> properties) {

    public AiMapping {
        properties = properties == null ? List.of() : List.copyOf(properties);
    }
}
