package dev.guidedmapping.core.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** The browser's state as sent to the server. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WorkingState(
        int formatVersion, String generatedAt, RepositoryInfo repository, List<WorkingMapping> mappings) {

    public WorkingState {
        mappings = List.copyOf(mappings);
    }
}
