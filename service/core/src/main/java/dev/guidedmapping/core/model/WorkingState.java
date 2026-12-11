package dev.guidedmapping.core.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** The browser's state as sent to the server. {@code groups} is empty when the state has none. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WorkingState(
        int formatVersion,
        String generatedAt,
        RepositoryInfo repository,
        List<WorkingMapping> mappings,
        List<Group> groups) {

    public WorkingState {
        mappings = List.copyOf(mappings);
        groups = groups == null ? List.of() : List.copyOf(groups);
    }
}
