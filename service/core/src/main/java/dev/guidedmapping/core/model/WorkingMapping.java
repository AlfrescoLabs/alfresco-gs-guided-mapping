package dev.guidedmapping.core.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;

/** A mapping with the fields the tool keeps while the user works. Never written to the export. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WorkingMapping(
        String id,
        String targetContentType,
        Source source,
        List<PropertyRow> properties,
        List<AcceptedFlag> acceptedFlags,
        ReviewStatus status,
        String reasonKey,
        Map<String, String> reasonParams,
        String editedBy,
        int rev) {

    public WorkingMapping {
        properties = List.copyOf(properties);
        acceptedFlags = acceptedFlags == null ? List.of() : List.copyOf(acceptedFlags);
        reasonParams = reasonParams == null ? Map.of() : Map.copyOf(reasonParams);
    }

    /** Rows 1 and later; row 0 is the generated content type row. */
    public List<PropertyRow> userRows() {
        return properties.stream().filter(row -> !row.markedGenerated()).toList();
    }

    @JsonIgnore
    public Mapping toMapping() {
        return new Mapping(id, targetContentType, source, properties, acceptedFlags);
    }
}
