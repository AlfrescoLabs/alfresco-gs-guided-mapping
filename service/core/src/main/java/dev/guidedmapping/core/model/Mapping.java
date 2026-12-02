package dev.guidedmapping.core.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.List;

/** One mapping of the export format. */
public record Mapping(
        String id,
        String targetContentType,
        Source source,
        List<PropertyRow> properties,
        List<AcceptedFlag> acceptedFlags) {

    public Mapping {
        properties = List.copyOf(properties);
        acceptedFlags = acceptedFlags == null ? List.of() : List.copyOf(acceptedFlags);
    }

    /** Rows 1 and later; row 0 is the generated content type row. */
    @JsonIgnore
    public List<PropertyRow> userRows() {
        return properties.stream().filter(row -> !row.markedGenerated()).toList();
    }
}
